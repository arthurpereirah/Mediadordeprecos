package service;

import domain.Preco;
import domain.Produto;
import infra.HibernateUtil;
import org.hibernate.Session;
import org.hibernate.Transaction;

import java.util.Date;
import java.util.List;

public class PrecoService {

    /**
     * Adiciona um novo preço ao produto identificado pelo índice da lista.
     * O preço é registrado com a data/hora atual.
     */
    public void adicionarPreco(Produto produto, Float valor) {
        adicionarPreco(produto, valor, null);
    }

    /**
     * Adiciona um preço com a loja de origem (usado pelo crawler).
     */
    public void adicionarPreco(Produto produto, Float valor, String loja) {
        try (Session session = HibernateUtil.getSessionFactory().openSession()) {
            Transaction tx = session.beginTransaction();

            Produto managed = session.get(Produto.class, produto.getId());
            if (managed == null) {
                System.out.println("[ERRO] Produto não encontrado no banco.");
                tx.rollback();
                return;
            }

            Preco novoPreco = new Preco(new Date(), valor, loja, managed);
            session.persist(novoPreco);

            // Atualiza também o campo preco principal do produto
            managed.setPreco(valor);

            tx.commit();
            if (loja != null) {
                System.out.printf("[OK] Preço R$ %.2f (%s) adicionado ao produto '%s'%n", valor, loja, managed.getNome());
            } else {
                System.out.printf("[OK] Preço R$ %.2f adicionado ao produto '%s'%n", valor, managed.getNome());
            }
        }
    }

    /**
     * Lista todos os preços registrados para um produto, do mais recente ao mais antigo.
     */
    public void listarHistorico(Produto produto) {
        try (Session session = HibernateUtil.getSessionFactory().openSession()) {
            List<Preco> historico = session
                    .createQuery(
                            "FROM Preco p WHERE p.produto.id = :id ORDER BY p.dataAtual DESC",
                            Preco.class)
                    .setParameter("id", produto.getId())
                    .getResultList();

            if (historico.isEmpty()) {
                System.out.println("Nenhum preço registrado para este produto.");
                return;
            }

            System.out.printf("=== Histórico de preços: %s ===%n", produto.getNome());
            System.out.printf("%-5s %-25s %-20s %s%n", "#", "Data/Hora", "Loja", "Preço (R$)");
            System.out.println("-".repeat(65));

            for (int i = 0; i < historico.size(); i++) {
                Preco p = historico.get(i);
                String lojaExibida = p.getLoja() != null ? p.getLoja() : "-";
                System.out.printf("%-5d %-25s %-20s R$ %.2f%n",
                        i + 1,
                        p.getDataAtual(),
                        lojaExibida,
                        p.getPreco());
            }
            System.out.println("-".repeat(65));
            System.out.printf("Total de registros: %d%n%n", historico.size());
        }
    }
}
