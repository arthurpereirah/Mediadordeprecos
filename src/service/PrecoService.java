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
        try (Session session = HibernateUtil.getSessionFactory().openSession()) {
            Transaction tx = session.beginTransaction();

            // Re-busca o produto gerenciado pela sessão atual
            Produto managed = session.get(Produto.class, produto.getId());
            if (managed == null) {
                System.out.println("[ERRO] Produto não encontrado no banco.");
                tx.rollback();
                return;
            }

            Preco novoPreco = new Preco(new Date(), valor, managed);
            session.persist(novoPreco);

            // Atualiza também o campo preco principal do produto
            managed.setPreco(valor);

            tx.commit();
            System.out.printf("[OK] Preço R$ %.2f adicionado ao produto '%s'%n", valor, managed.getNome());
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

            System.out.printf("%n=== Histórico de preços: %s ===%n", produto.getNome());
            System.out.printf("%-5s %-25s %s%n", "#", "Data/Hora", "Preço (R$)");
            System.out.println("-".repeat(45));

            for (int i = 0; i < historico.size(); i++) {
                Preco p = historico.get(i);
                System.out.printf("%-5d %-25s R$ %.2f%n",
                        i + 1,
                        p.getDataAtual(),
                        p.getPreco());
            }
            System.out.println("-".repeat(45));
            System.out.printf("Total de registros: %d%n%n", historico.size());
        }
    }
}
