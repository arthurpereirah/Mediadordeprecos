package service;

import domain.LinkProduto;
import domain.Produto;
import infra.HibernateUtil;
import org.hibernate.Session;
import org.hibernate.Transaction;

import java.util.List;

/**
 * Serviço responsável por gerenciar os links de lojas associados a um produto.
 * Segue o mesmo padrão de PrecoService já existente no projeto.
 */
public class LinkService {

    /**
     * Adiciona um novo link (loja + URL) ao produto informado.
     */
    public void adicionarLink(Produto produto, String loja, String url) {
        try (Session session = HibernateUtil.getSessionFactory().openSession()) {
            Transaction tx = session.beginTransaction();

            Produto managed = session.get(Produto.class, produto.getId());
            if (managed == null) {
                System.out.println("[ERRO] Produto não encontrado no banco.");
                tx.rollback();
                return;
            }

            LinkProduto link = new LinkProduto(loja, url, managed);
            session.persist(link);
            tx.commit();
            System.out.printf("[OK] Link da loja '%s' adicionado ao produto '%s'%n", loja, managed.getNome());
        }
    }

    /**
     * Remove um link pelo seu índice na lista do produto.
     */
    public void removerLink(Produto produto, int indice) {
        List<LinkProduto> links = listarLinks(produto);
        if (indice < 0 || indice >= links.size()) {
            System.out.println("[ERRO] Índice inválido.");
            return;
        }
        LinkProduto link = links.get(indice);
        try (Session session = HibernateUtil.getSessionFactory().openSession()) {
            Transaction tx = session.beginTransaction();
            LinkProduto managed = session.get(LinkProduto.class, link.getId());
            if (managed != null) {
                session.remove(managed);
                System.out.printf("[OK] Link da loja '%s' removido.%n", managed.getLoja());
            }
            tx.commit();
        }
    }

    /**
     * Lista todos os links cadastrados para um produto.
     */
    public List<LinkProduto> listarLinks(Produto produto) {
        try (Session session = HibernateUtil.getSessionFactory().openSession()) {
            return session.createQuery(
                            "FROM LinkProduto l WHERE l.produto.id = :id ORDER BY l.loja",
                            LinkProduto.class)
                    .setParameter("id", produto.getId())
                    .getResultList();
        }
    }

    /**
     * Exibe os links do produto formatados no console.
     */
    public void exibirLinks(Produto produto) {
        List<LinkProduto> links = listarLinks(produto);
        if (links.isEmpty()) {
            System.out.println("Nenhum link cadastrado para este produto.");
            return;
        }
        System.out.printf("%n=== Links do produto: %s ===%n", produto.getNome());
        System.out.printf("%-5s %-20s %s%n", "#", "Loja", "URL");
        System.out.println("-".repeat(70));
        for (int i = 0; i < links.size(); i++) {
            LinkProduto l = links.get(i);
            System.out.printf("%-5d %-20s %s%n", i, l.getLoja(), l.getUrl());
        }
        System.out.println("-".repeat(70));
    }
}
