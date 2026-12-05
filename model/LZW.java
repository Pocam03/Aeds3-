package model;

import java.io.ByteArrayOutputStream;
import java.util.HashMap;

/**
 * Compressão LZW (Lempel-Ziv-Welch) sobre bytes, com códigos de largura
 * variável de 9 a 16 bits.
 *
 * O dicionário começa com as 256 sequências de um byte (códigos 0..255).
 * A cada passo o compressor estende a sequência atual enquanto ela existir
 * no dicionário; quando não existe mais, emite o código da maior sequência
 * conhecida e cadastra a sequência nova (anterior + próximo byte).
 *
 * O dicionário não é gravado na saída: o descompressor o reconstrói
 * sozinho, cadastrando as mesmas entradas na mesma ordem. Quando o
 * dicionário atinge 2^16 entradas, ele para de crescer.
 *
 * Largura dos códigos: o compressor usa a quantidade de bits necessária
 * para representar o próximo código livre. O descompressor está sempre uma
 * entrada "atrasado" (só cadastra depois de ler o código seguinte), por
 * isso usa o próximo código livre + 1, o que mantém os dois sincronizados.
 */
public class LZW {
    private static final int BITS_MIN = 9;
    private static final int BITS_MAX = 16;
    private static final int TAMANHO_MAX_DICIONARIO = 1 << BITS_MAX; // 65536

    public static byte[] compactar(byte[] entrada) {
        BitWriter saida = new BitWriter();
        if (entrada.length == 0) return saida.toByteArray();

        // chave = (código do prefixo << 8) | próximo byte  ->  código da sequência
        HashMap<Integer, Integer> dicionario = new HashMap<>();
        int proximoCodigo = 256;

        int atual = entrada[0] & 0xFF; // código da sequência corrente
        for (int i = 1; i < entrada.length; i++) {
            int b = entrada[i] & 0xFF;
            int chave = (atual << 8) | b;
            Integer codigo = dicionario.get(chave);
            if (codigo != null) {
                atual = codigo;
            } else {
                saida.escrever(atual, larguraPara(proximoCodigo));
                if (proximoCodigo < TAMANHO_MAX_DICIONARIO) {
                    dicionario.put(chave, proximoCodigo++);
                }
                atual = b;
            }
        }
        saida.escrever(atual, larguraPara(proximoCodigo));
        return saida.toByteArray();
    }

    /**
     * @param tamanhoOriginal quantidade de bytes da entrada original; serve
     *                        para saber onde terminam os códigos, já que o
     *                        último byte compactado pode ter bits de enchimento.
     */
    public static byte[] descompactar(byte[] compactado, int tamanhoOriginal) {
        ByteArrayOutputStream saida = new ByteArrayOutputStream(tamanhoOriginal);
        if (tamanhoOriginal == 0) return saida.toByteArray();

        byte[][] dicionario = new byte[TAMANHO_MAX_DICIONARIO][];
        for (int i = 0; i < 256; i++) dicionario[i] = new byte[]{(byte) i};
        int proximoCodigo = 256;

        BitReader entrada = new BitReader(compactado);
        byte[] anterior = dicionario[entrada.ler(larguraPara(proximoCodigo))];
        saida.write(anterior, 0, anterior.length);

        while (saida.size() < tamanhoOriginal) {
            int codigo = entrada.ler(larguraPara(proximoCodigo + 1));
            byte[] sequencia;
            if (codigo < proximoCodigo) {
                sequencia = dicionario[codigo];
            } else if (codigo == proximoCodigo) {
                // caso especial do LZW: a sequência é "anterior + primeiro byte de anterior"
                sequencia = concatenar(anterior, anterior[0]);
            } else {
                throw new IllegalStateException("Arquivo compactado corrompido (código " + codigo + " inválido)");
            }
            saida.write(sequencia, 0, sequencia.length);

            if (proximoCodigo < TAMANHO_MAX_DICIONARIO) {
                dicionario[proximoCodigo++] = concatenar(anterior, sequencia[0]);
            }
            anterior = sequencia;
        }

        if (saida.size() != tamanhoOriginal) {
            throw new IllegalStateException("Arquivo compactado corrompido (tamanho descompactado incorreto)");
        }
        return saida.toByteArray();
    }

    /** Bits necessários para representar códigos menores que {@code proximoCodigo}, entre 9 e 16. */
    private static int larguraPara(int proximoCodigo) {
        int bits = 32 - Integer.numberOfLeadingZeros(proximoCodigo);
        return Math.max(BITS_MIN, Math.min(BITS_MAX, bits));
    }

    private static byte[] concatenar(byte[] prefixo, byte ultimo) {
        byte[] r = new byte[prefixo.length + 1];
        System.arraycopy(prefixo, 0, r, 0, prefixo.length);
        r[prefixo.length] = ultimo;
        return r;
    }

    /** Grava valores com quantidade arbitrária de bits, do bit mais significativo para o menos. */
    private static class BitWriter {
        private final ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        private int buffer = 0;   // bits ainda não gravados, alinhados à direita
        private int nBits = 0;    // quantos bits válidos há no buffer

        void escrever(int valor, int largura) {
            for (int i = largura - 1; i >= 0; i--) {
                buffer = (buffer << 1) | ((valor >>> i) & 1);
                nBits++;
                if (nBits == 8) {
                    bytes.write(buffer);
                    buffer = 0;
                    nBits = 0;
                }
            }
        }

        byte[] toByteArray() {
            if (nBits > 0) { // completa o último byte com zeros
                bytes.write(buffer << (8 - nBits));
                buffer = 0;
                nBits = 0;
            }
            return bytes.toByteArray();
        }
    }

    private static class BitReader {
        private final byte[] dados;
        private long posicaoBit = 0;

        BitReader(byte[] dados) {
            this.dados = dados;
        }

        int ler(int largura) {
            int valor = 0;
            for (int i = 0; i < largura; i++) {
                int indice = (int) (posicaoBit >>> 3);
                if (indice >= dados.length) {
                    throw new IllegalStateException("Arquivo compactado corrompido (fim inesperado)");
                }
                int bit = (dados[indice] >>> (7 - (posicaoBit & 7))) & 1;
                valor = (valor << 1) | bit;
                posicaoBit++;
            }
            return valor;
        }
    }
}
