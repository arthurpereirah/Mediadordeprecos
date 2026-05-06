package infrastructure;

import org.hibernate.SessionFactory;
import org.hibernate.cfg.Configuration;

/**
 * Classe utilitária que gerencia o ciclo de vida do SessionFactory do Hibernate.
 * O SessionFactory é criado uma única vez (singleton) e reutilizado durante
 * toda a execução da aplicação, pois é um objeto pesado e thread-safe.
 */
public class HibernateUtil {

    private static final SessionFactory sessionFactory = buildSessionFactory();

    private static SessionFactory buildSessionFactory() {
        try {
            // Carrega as configurações do arquivo hibernate.cfg.xml
            return new Configuration().configure("resources/hibernate.cfg.xml").buildSessionFactory();
        } catch (Exception ex) {
            System.err.println("Erro ao criar o SessionFactory: " + ex.getMessage());
            throw new ExceptionInInitializerError(ex);
        }
    }

    /**
     * Retorna o SessionFactory singleton.
     */
    public static SessionFactory getSessionFactory() {
        return sessionFactory;
    }

    /**
     * Fecha o SessionFactory ao encerrar a aplicação.
     * Chame este método no final do main().
     */
    public static void shutdown() {
        if (sessionFactory != null && !sessionFactory.isClosed()) {
            sessionFactory.close();
            System.out.println("[HibernateUtil] SessionFactory encerrado.");
        }
    }
}
