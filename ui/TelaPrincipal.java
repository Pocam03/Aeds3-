package ui;

import java.awt.*;
import java.io.File;
import javax.swing.*;
import javax.swing.filechooser.FileNameExtensionFilter;
import model.Backup;

public class TelaPrincipal extends JFrame {
    private final ClientePanel painelClientes;
    private final JogoPanel painelJogos;
    private final CupomPanel painelCupons;
    private final PedidoPanel painelPedidos;

    public TelaPrincipal() throws Exception {
        super("Loja de Jogos — Admin");
        setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);

        painelClientes = new ClientePanel();
        painelJogos = new JogoPanel();
        painelCupons = new CupomPanel();
        painelPedidos = new PedidoPanel(true);

        JTabbedPane abas = new JTabbedPane();
        abas.addTab("Clientes", painelClientes);
        abas.addTab("Jogos", painelJogos);
        abas.addTab("Cupons", painelCupons);
        abas.addTab("Pedidos", painelPedidos);

        setJMenuBar(criarMenuBackup());
        setLayout(new BorderLayout());
        add(abas, BorderLayout.CENTER);
        add(UiUtil.barraVoltar(this), BorderLayout.SOUTH);
        setMinimumSize(new Dimension(820, 520));
        setLocationRelativeTo(null);
    }

    // Ao fechar a janela (Voltar, restauração), libera os arquivos abertos pelos DAOs.
    @Override
    public void dispose() {
        fecharDados();
        super.dispose();
    }

    private void fecharDados() {
        painelClientes.fechar();
        painelJogos.fechar();
        painelCupons.fechar();
        painelPedidos.fechar();
    }

    private JMenuBar criarMenuBackup() {
        JMenu menu = new JMenu("Backup");
        JMenuItem itemBackup = new JMenuItem("Fazer backup (LZW)...");
        JMenuItem itemRestaurar = new JMenuItem("Restaurar backup...");
        itemBackup.addActionListener(e -> fazerBackup());
        itemRestaurar.addActionListener(e -> restaurarBackup());
        menu.add(itemBackup);
        menu.add(itemRestaurar);

        JMenuBar barra = new JMenuBar();
        barra.add(menu);
        return barra;
    }

    private JFileChooser seletorBackup() {
        JFileChooser seletor = new JFileChooser(new File("."));
        seletor.setFileFilter(new FileNameExtensionFilter("Backup compactado (*.lzw)", "lzw"));
        return seletor;
    }

    private void fazerBackup() {
        JFileChooser seletor = seletorBackup();
        seletor.setSelectedFile(new File("backup.lzw"));
        if (seletor.showSaveDialog(this) != JFileChooser.APPROVE_OPTION) return;

        File destino = seletor.getSelectedFile();
        if (!destino.getName().toLowerCase().endsWith(".lzw")) {
            destino = new File(destino.getPath() + ".lzw");
        }
        if (destino.exists() && !UiUtil.confirmar(this, "O arquivo " + destino.getName() + " já existe. Substituir?")) {
            return;
        }

        try {
            Backup.Resultado r = Backup.criarBackup(destino);
            UiUtil.info(this, "Backup concluído", String.format(
                    "Backup gravado em:%n%s%n%n" +
                    "Arquivos incluídos: %d%n" +
                    "Tamanho original: %d bytes%n" +
                    "Tamanho compactado: %d bytes%n" +
                    "Redução: %.1f%%",
                    destino.getAbsolutePath(), r.quantidadeArquivos,
                    r.bytesOriginais, r.bytesCompactados, r.taxaReducao()));
        } catch (Exception ex) {
            UiUtil.erro(this, "Erro ao fazer backup", ex);
        }
    }

    private void restaurarBackup() {
        JFileChooser seletor = seletorBackup();
        if (seletor.showOpenDialog(this) != JFileChooser.APPROVE_OPTION) return;
        File origem = seletor.getSelectedFile();

        if (!UiUtil.confirmar(this, "Todos os dados e índices atuais serão substituídos pelo conteúdo de\n"
                + origem.getName() + ". Deseja continuar?")) {
            return;
        }

        // Fecha os arquivos antes de mexer no disco: no Windows um arquivo
        // aberto não pode ser apagado, e a restauração precisa remover os
        // arquivos criados depois do backup.
        fecharDados();
        try {
            Backup.Resultado r = Backup.restaurar(origem);
            UiUtil.info(this, "Restauração concluída", String.format(
                    "%d arquivos restaurados (%d bytes).%nA tela será recarregada com os dados restaurados.",
                    r.quantidadeArquivos, r.bytesOriginais));
        } catch (Backup.RestauracaoParcialException ex) {
            UiUtil.erro(this, "Restauração incompleta", ex); // disco já mudou
        } catch (Exception ex) {
            UiUtil.erro(this, "Erro ao restaurar backup", ex); // nada foi alterado em disco
        }

        // Em qualquer caso a tela é recriada: os DAOs desta já foram fechados e,
        // se a restauração ocorreu, os novos reabrem os arquivos restaurados.
        dispose();
        try {
            new TelaPrincipal().setVisible(true);
        } catch (Exception ex) {
            UiUtil.erro(null, "Erro ao recarregar", ex);
            MainUI.escolherPerfil();
        }
    }
}
