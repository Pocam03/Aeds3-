package model;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;

/**
 * Casamento de padrões pelo algoritmo KMP (Knuth-Morris-Pratt).
 *
 * Pré-processamento: para cada posição j do padrão, a tabela de falha
 * guarda o tamanho do maior prefixo próprio de padrao[0..j] que também é
 * sufixo dele. Quando ocorre uma divergência depois de j caracteres
 * casados, o algoritmo continua a comparação a partir de falha[j-1] em vez
 * de recomeçar do zero, e o índice do texto nunca volta. Custo O(n + m).
 *
 * Nenhuma função pronta de busca em String (indexOf, contains, matches,
 * regex) é usada: todas as comparações são feitas caractere a caractere.
 */
public class KMP {

    /** Resultado de uma busca: posições (no texto normalizado) e quantidade de comparações feitas. */
    public static class Resultado {
        public final List<Integer> posicoes;
        public final long comparacoes;

        Resultado(List<Integer> posicoes, long comparacoes) {
            this.posicoes = posicoes;
            this.comparacoes = comparacoes;
        }

        public boolean encontrou() {
            return !posicoes.isEmpty();
        }
    }

    private final char[] padrao;
    private final int[] falha;
    private final boolean ignorarCaixaEAcentos;

    /**
     * Pré-processa o padrão uma única vez; o mesmo objeto pode então ser
     * usado para buscar em vários textos (ex.: o título de cada jogo).
     *
     * @param ignorarCaixaEAcentos se true, "Ação" casa com "acao", "AÇÃO" etc.
     */
    public KMP(String padrao, boolean ignorarCaixaEAcentos) {
        this.ignorarCaixaEAcentos = ignorarCaixaEAcentos;
        this.padrao = preparar(padrao);
        this.falha = construirTabelaFalha(this.padrao);
    }

    /** Todas as ocorrências do padrão no texto (inclusive sobrepostas). */
    public Resultado buscar(String textoOriginal) {
        char[] texto = preparar(textoOriginal);
        List<Integer> posicoes = new ArrayList<>();
        long comparacoes = 0;
        int m = padrao.length;
        if (m == 0) return new Resultado(posicoes, 0);

        int j = 0; // quantos caracteres do padrão já estão casados
        for (int i = 0; i < texto.length; i++) {
            while (j > 0 && texto[i] != padrao[j]) {
                comparacoes++;
                j = falha[j - 1]; // reaproveita o prefixo que já casou
            }
            comparacoes++;
            if (texto[i] == padrao[j]) {
                j++;
                if (j == m) {
                    posicoes.add(i - m + 1);
                    j = falha[j - 1]; // continua procurando ocorrências sobrepostas
                }
            }
        }
        return new Resultado(posicoes, comparacoes);
    }

    public int[] getTabelaFalha() {
        return falha.clone();
    }

    /** falha[j] = tamanho do maior prefixo próprio de padrao[0..j] que também é sufixo dele. */
    static int[] construirTabelaFalha(char[] p) {
        int[] falha = new int[p.length];
        int k = 0;
        for (int j = 1; j < p.length; j++) {
            while (k > 0 && p[j] != p[k]) k = falha[k - 1];
            if (p[j] == p[k]) k++;
            falha[j] = k;
        }
        return falha;
    }

    private char[] preparar(String s) {
        if (s == null) return new char[0];
        if (!ignorarCaixaEAcentos) return s.toCharArray();

        // decompõe "ç" em "c" + cedilha combinante etc. e descarta as marcas combinantes
        char[] decomposto = Normalizer.normalize(s, Normalizer.Form.NFD).toCharArray();
        char[] saida = new char[decomposto.length];
        int n = 0;
        for (char c : decomposto) {
            if (Character.getType(c) == Character.NON_SPACING_MARK) continue;
            saida[n++] = Character.toLowerCase(c);
        }
        char[] r = new char[n];
        System.arraycopy(saida, 0, r, 0, n);
        return r;
    }
}
