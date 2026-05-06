package infrastructure;

import domain.Produto;
import org.hibernate.Session;
import org.hibernate.Transaction;

import java.util.List;

/**
 * Repositório responsável por todas as operações de banco de dados
 * relacionadas à entidade Produto (CRUD completo via Hibernate).
 */
public class ProdutoRepository {

    /**
     * Persiste um novo Produto no banco de dados.
     */
    public void salvar(Produto produto) {
        Transaction transaction = null;
        try (Session session = HibernateUtil.getSessionFactory().openSession()) {
            transaction = session.beginTransaction();
            session.persist(produto);
            transaction.commit();
            System.out.println("[DB] Produto salvo: " + produto.getNome());
        } catch (Exception e) {
            if (transaction != null) transaction.rollback();
            System.err.println("[DB] Erro ao salvar produto: " + e.getMessage());
        }
    }

    /**
     * Atualiza um Produto existente no banco de dados.
     */
    public void atualizar(Produto produto) {
        Transaction transaction = null;
        try (Session session = HibernateUtil.getSessionFactory().openSession()) {
            transaction = session.beginTransaction();
            session.merge(produto);
            transaction.commit();
            System.out.println("[DB] Produto atualizado: " + produto.getNome());
        } catch (Exception e) {
            if (transaction != null) transaction.rollback();
            System.err.println("[DB] Erro ao atualizar produto: " + e.getMessage());
        }
    }

    /**
     * Remove um Produto do banco de dados pelo seu ID.
     */
    public void remover(String id) {
        Transaction transaction = null;
        try (Session session = HibernateUtil.getSessionFactory().openSession()) {
            transaction = session.beginTransaction();
            Produto produto = session.get(Produto.class, id);
            if (produto != null) {
                session.remove(produto);
                System.out.println("[DB] Produto removido: " + produto.getNome());
            } else {
                System.out.println("[DB] Produto não encontrado com id: " + id);
            }
            transaction.commit();
        } catch (Exception e) {
            if (transaction != null) transaction.rollback();
            System.err.println("[DB] Erro ao remover produto: " + e.getMessage());
        }
    }

    /**
     * Busca um Produto pelo ID.
     */
    public Produto buscarPorId(String id) {
        try (Session session = HibernateUtil.getSessionFactory().openSession()) {
            return session.get(Produto.class, id);
        } catch (Exception e) {
            System.err.println("[DB] Erro ao buscar produto: " + e.getMessage());
            return null;
        }
    }

    /**
     * Retorna todos os Produtos cadastrados no banco de dados.
     */
    public List<Produto> listarTodos() {
        try (Session session = HibernateUtil.getSessionFactory().openSession()) {
            return session.createQuery("FROM Produto", Produto.class).list();
        } catch (Exception e) {
            System.err.println("[DB] Erro ao listar produtos: " + e.getMessage());
            return List.of();
        }
    }
}
