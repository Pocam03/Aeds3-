package model;

import java.io.*;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.CRC32;

/**
 * Backup completo da pasta de dados (arquivos de dados e índices) num único
 * arquivo compactado com LZW, e restauração a partir dele.
 *
 * Formato do arquivo de backup:
 * <pre>
 *   "LZWB"            4 bytes  identificador do formato
 *   versão            int
 *   tamanho original  int      bytes do pacote antes da compactação
 *   CRC32             long     do pacote antes da compactação (verifica a integridade)
 *   dados LZW         resto do arquivo
 * </pre>
 * O "pacote" (o que é compactado) é a concatenação de todos os arquivos:
 * <pre>
 *   quantidade de arquivos   int
 *   para cada arquivo: caminho relativo (UTF), tamanho (int), bytes
 * </pre>
 * Compactar o pacote inteiro de uma vez, em vez de cada arquivo separado,
 * deixa o LZW aproveitar as repetições entre arquivos parecidos.
 */
public class Backup {
    public static final String PASTA_DADOS = "./dados";
    private static final byte[] ASSINATURA = {'L', 'Z', 'W', 'B'};
    private static final int VERSAO = 1;
    private static final String EXTENSAO = ".lzw";

    /** Resumo de uma operação, para exibir ao usuário. */
    public static class Resultado {
        public final int quantidadeArquivos;
        public final long bytesOriginais;
        public final long bytesCompactados;

        Resultado(int quantidadeArquivos, long bytesOriginais, long bytesCompactados) {
            this.quantidadeArquivos = quantidadeArquivos;
            this.bytesOriginais = bytesOriginais;
            this.bytesCompactados = bytesCompactados;
        }

        /** Percentual de redução de tamanho (negativo se o backup ficou maior). */
        public double taxaReducao() {
            return bytesOriginais == 0 ? 0 : 100.0 * (bytesOriginais - bytesCompactados) / bytesOriginais;
        }
    }

    /** Os arquivos do backup já foram gravados, mas sobrou algum arquivo extra na pasta de dados. */
    public static class RestauracaoParcialException extends IOException {
        RestauracaoParcialException(String mensagem) {
            super(mensagem);
        }
    }

    public static Resultado criarBackup(File arquivoBackup) throws Exception {
        return criarBackup(new File(PASTA_DADOS), arquivoBackup);
    }

    public static Resultado restaurar(File arquivoBackup) throws Exception {
        return restaurar(arquivoBackup, new File(PASTA_DADOS));
    }

    public static Resultado criarBackup(File pastaDados, File arquivoBackup) throws Exception {
        if (!pastaDados.isDirectory()) {
            throw new FileNotFoundException("Pasta de dados não encontrada: " + pastaDados.getPath());
        }

        List<File> arquivos = new ArrayList<>();
        listarArquivos(pastaDados, arquivos);
        File backupCanonico = arquivoBackup.getCanonicalFile();
        arquivos.removeIf(f -> {
            try {
                return f.getCanonicalFile().equals(backupCanonico);
            } catch (IOException e) {
                return false;
            }
        });

        // monta o pacote com todos os arquivos
        ByteArrayOutputStream bufferPacote = new ByteArrayOutputStream();
        DataOutputStream pacote = new DataOutputStream(bufferPacote);
        pacote.writeInt(arquivos.size());
        for (File f : arquivos) {
            byte[] conteudo = Files.readAllBytes(f.toPath());
            pacote.writeUTF(caminhoRelativo(pastaDados, f));
            pacote.writeInt(conteudo.length);
            pacote.write(conteudo);
        }
        pacote.flush();
        byte[] original = bufferPacote.toByteArray();
        byte[] compactado = LZW.compactar(original);

        File pai = arquivoBackup.getAbsoluteFile().getParentFile();
        if (pai != null && !pai.exists()) pai.mkdirs();

        try (DataOutputStream saida = new DataOutputStream(
                new BufferedOutputStream(new FileOutputStream(arquivoBackup)))) {
            saida.write(ASSINATURA);
            saida.writeInt(VERSAO);
            saida.writeInt(original.length);
            saida.writeLong(crc32(original));
            saida.write(compactado);
        }

        return new Resultado(arquivos.size(), original.length, arquivoBackup.length());
    }

    /**
     * Restaura a pasta de dados a partir do backup. Primeiro descompacta e
     * valida tudo em memória; só depois de confirmar que o backup está
     * íntegro é que algum arquivo em disco é alterado.
     *
     * Os arquivos da pasta de dados que não fazem parte do backup são
     * removidos, para que ela fique exatamente igual ao momento do backup.
     *
     * Os DAOs guardam estado em memória (ex.: o diretório do hash
     * extensível), então depois da restauração eles devem ser recriados.
     */
    public static Resultado restaurar(File arquivoBackup, File pastaDados) throws Exception {
        byte[] bruto = Files.readAllBytes(arquivoBackup.toPath());
        DataInputStream entrada = new DataInputStream(new ByteArrayInputStream(bruto));

        if (bruto.length < 20) throw new IOException("Arquivo de backup inválido (muito pequeno).");
        byte[] assinatura = new byte[ASSINATURA.length];
        entrada.readFully(assinatura);
        for (int i = 0; i < ASSINATURA.length; i++) {
            if (assinatura[i] != ASSINATURA[i]) throw new IOException("O arquivo escolhido não é um backup deste aplicativo.");
        }
        int versao = entrada.readInt();
        if (versao != VERSAO) throw new IOException("Versão de backup não suportada: " + versao);
        int tamanhoOriginal = entrada.readInt();
        long crcEsperado = entrada.readLong();

        byte[] compactado = new byte[entrada.available()];
        entrada.readFully(compactado);

        byte[] original;
        try {
            original = LZW.descompactar(compactado, tamanhoOriginal);
        } catch (RuntimeException e) {
            throw new IOException("Backup corrompido: " + e.getMessage(), e);
        }
        if (crc32(original) != crcEsperado) {
            throw new IOException("Backup corrompido: o CRC32 não confere com o original.");
        }

        // lê o pacote inteiro antes de mexer no disco
        Map<String, byte[]> arquivos = new LinkedHashMap<>();
        DataInputStream pacote = new DataInputStream(new ByteArrayInputStream(original));
        int quantidade = pacote.readInt();
        File raiz = pastaDados.getCanonicalFile();
        for (int i = 0; i < quantidade; i++) {
            String caminho = pacote.readUTF();
            byte[] conteudo = new byte[pacote.readInt()];
            pacote.readFully(conteudo);
            File destino = new File(raiz, caminho).getCanonicalFile();
            if (!destino.toPath().startsWith(raiz.toPath())) {
                throw new IOException("Backup inválido: caminho fora da pasta de dados (" + caminho + ")");
            }
            arquivos.put(caminho, conteudo);
        }

        // grava os arquivos. Usa RandomAccessFile + setLength para sobrescrever
        // no lugar, o que funciona mesmo que o arquivo ainda esteja aberto por
        // algum DAO antigo (no Windows, um arquivo aberto não pode ser apagado).
        long total = 0;
        for (Map.Entry<String, byte[]> e : arquivos.entrySet()) {
            File destino = new File(raiz, e.getKey());
            File pai = destino.getParentFile();
            if (pai != null && !pai.exists()) pai.mkdirs();
            try (RandomAccessFile raf = new RandomAccessFile(destino, "rw")) {
                raf.setLength(0);
                raf.write(e.getValue());
            }
            total += e.getValue().length;
        }

        // remove o que não existia no momento do backup (ex.: um índice criado depois)
        List<String> naoRemovidos = new ArrayList<>();
        List<File> atuais = new ArrayList<>();
        listarArquivos(raiz, atuais);
        for (File f : atuais) {
            if (!arquivos.containsKey(caminhoRelativo(raiz, f)) && !f.delete()) {
                naoRemovidos.add(f.getPath());
            }
        }
        if (!naoRemovidos.isEmpty()) {
            throw new RestauracaoParcialException("Os arquivos do backup foram restaurados, mas estes arquivos criados depois do backup "
                    + "não puderam ser removidos (feche o aplicativo e apague-os): " + naoRemovidos);
        }

        return new Resultado(arquivos.size(), total, bruto.length);
    }

    private static void listarArquivos(File pasta, List<File> saida) {
        File[] filhos = pasta.listFiles();
        if (filhos == null) return;
        List<File> ordenados = new ArrayList<>();
        Collections.addAll(ordenados, filhos);
        ordenados.sort((a, b) -> a.getName().compareTo(b.getName()));
        for (File f : ordenados) {
            if (f.isDirectory()) {
                listarArquivos(f, saida);
            } else if (!f.getName().endsWith(EXTENSAO)) { // nunca inclui backups dentro do backup
                saida.add(f);
            }
        }
    }

    /** Caminho relativo à pasta de dados, sempre com '/' (independe do sistema operacional). */
    private static String caminhoRelativo(File raiz, File arquivo) throws IOException {
        return raiz.getCanonicalFile().toPath()
                .relativize(arquivo.getCanonicalFile().toPath())
                .toString().replace('\\', '/');
    }

    private static long crc32(byte[] dados) {
        CRC32 crc = new CRC32();
        crc.update(dados, 0, dados.length);
        return crc.getValue();
    }
}
