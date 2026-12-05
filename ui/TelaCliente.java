package ui;

import java.awt.*;
import javax.swing.*;

/**
 * Espelha PrincipalView.exibirMenuCliente() do console: o perfil Cliente só
 * tem acesso a Pedidos (buscar, listar por CPF, novo pedido, alterar
 * jogos/cupom, cancelar) — nada de Clientes/Jogos/Cupons.
 */
public class TelaCliente extends JFrame {
    private final PedidoPanel painelPedidos;

    public TelaCliente() throws Exception {
        super("Loja de Jogos — Cliente");
        setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);

        painelPedidos = new PedidoPanel(false);
        setLayout(new BorderLayout());
        add(painelPedidos, BorderLayout.CENTER);
        add(UiUtil.barraVoltar(this), BorderLayout.SOUTH);

        setMinimumSize(new Dimension(760, 480));
        setLocationRelativeTo(null);
    }

    //Ao fechar a janela (Voltar), libera os arquivos abertos pelos DAOs.
    @Override
    public void dispose() {
        painelPedidos.fechar();
        super.dispose();
    }
}
