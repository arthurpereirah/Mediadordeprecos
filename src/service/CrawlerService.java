package service;

import com.microsoft.playwright.*;
import domain.LinkProduto;
import domain.Produto;
import infra.HibernateUtil;
import org.hibernate.Session;

import java.util.List;
import java.util.Map;

/**
 * Serviço de crawler que percorre todos os produtos e seus links,
 * busca o preço atual em cada loja e salva o menor preço no histórico.
 */
public class CrawlerService {

    private final PrecoService precoService = new PrecoService();
    private final LinkService linkService = new LinkService();

    public void executar() {
        List<Produto> produtos = listarTodos();

        if (produtos.isEmpty()) {
            System.out.println("Nenhum produto cadastrado para rastrear.");
            return;
        }

        System.out.printf("%n=== Crawler iniciado — %d produto(s) ===%n%n", produtos.size());

        try (Playwright playwright = Playwright.create()) {
            BrowserContext context = playwright.chromium().launchPersistentContext(
                    java.nio.file.Path.of(BuscaService.CHROME_PROFILE_DIR),
                    new BrowserType.LaunchPersistentContextOptions()
                            .setHeadless(true)
                            .setExecutablePath(java.nio.file.Path.of(BuscaService.CHROME_PATH))
                            .setUserAgent(BuscaService.USER_AGENT)
                            .setViewportSize(1920, 1080)
                            .setLocale("pt-BR")
                            .setTimezoneId("America/Sao_Paulo")
                            .setArgs(List.of(
                                    "--disable-blink-features=AutomationControlled",
                                    "--no-sandbox",
                                    "--disable-dev-shm-usage",
                                    "--window-size=1920,1080"
                            ))
                            .setExtraHTTPHeaders(Map.of(
                                    "Accept-Language", "pt-BR,pt;q=0.9,en-US;q=0.8"
                            ))
            );

            context.addInitScript(BuscaService.STEALTH_SCRIPT);

            for (Produto produto : produtos) {
                executarParaProduto(produto, context);
            }

            context.close();
        } catch (Exception e) {
            System.err.println("Erro crítico no crawler: " + e.getMessage());
        }

        System.out.println("%n=== Crawler finalizado. ===%n");
    }

    /**
     * Inicia uma sessão isolada do Playwright e roda o crawler apenas para o produto informado.
     */
    public void executarParaProduto(Produto produto) {
        System.out.printf("%n=== Iniciando atualização automática para: %s ===%n", produto.getNome());
        try (Playwright playwright = Playwright.create()) {
            BrowserContext context = playwright.chromium().launchPersistentContext(
                    java.nio.file.Path.of(BuscaService.CHROME_PROFILE_DIR),
                    new BrowserType.LaunchPersistentContextOptions()
                            .setHeadless(true)
                            .setExecutablePath(java.nio.file.Path.of(BuscaService.CHROME_PATH))
                            .setUserAgent(BuscaService.USER_AGENT)
                            .setViewportSize(1920, 1080)
                            .setLocale("pt-BR")
                            .setTimezoneId("America/Sao_Paulo")
                            .setArgs(List.of(
                                    "--disable-blink-features=AutomationControlled",
                                    "--no-sandbox",
                                    "--disable-dev-shm-usage",
                                    "--window-size=1920,1080"
                            ))
                            .setExtraHTTPHeaders(Map.of(
                                    "Accept-Language", "pt-BR,pt;q=0.9,en-US;q=0.8"
                            ))
            );

            context.addInitScript(BuscaService.STEALTH_SCRIPT);
            executarParaProduto(produto, context);
            context.close();
        } catch (Exception e) {
            System.err.println("Erro crítico ao rodar crawler para produto único: " + e.getMessage());
        }
    }

    private void executarParaProduto(Produto produto, BrowserContext context) {
        List<LinkProduto> links = linkService.listarLinks(produto);

        if (links.isEmpty()) {
            System.out.printf("[AVISO] Produto '%s' não possui links cadastrados.%n", produto.getNome());
            return;
        }

        System.out.printf("--- Produto: %s ---%n", produto.getNome());

        String lojaComMenorPreco = null;
        Float menorPreco = null;

        for (LinkProduto link : links) {
            System.out.printf("  Verificando %s: %s%n", link.getLoja(), link.getUrl());
            Page page = null;
            try {
                page = context.newPage();
                page.navigate(link.getUrl(), new Page.NavigateOptions()
                        .setTimeout(25_000)
                        .setWaitUntil(com.microsoft.playwright.options.WaitUntilState.DOMCONTENTLOADED));
                page.waitForTimeout(5000); // delay anti-bot (aumentado para evitar detecção)

                Map<String, String> detalhes = BuscaService.extrairDetalhesProduto(page);
                Float preco = BuscaService.parsePreco(detalhes.getOrDefault("preco", "0"));

                if (preco != null && preco > 0) {
                    System.out.printf("  → R$ %.2f encontrado na loja %s%n", preco, link.getLoja());
                    if (menorPreco == null || preco < menorPreco) {
                        menorPreco = preco;
                        lojaComMenorPreco = link.getLoja();
                    }
                } else {
                    System.out.printf("  → Preço não encontrado na loja %s%n", link.getLoja());
                }
            } catch (Exception e) {
                System.out.printf("  → Erro ao acessar %s: %s%n", link.getLoja(), e.getMessage());
            } finally {
                if (page != null) page.close();
            }
        }

        if (menorPreco != null) {
            System.out.printf("  ✓ Menor preço: R$ %.2f na loja %s. Salvando no histórico...%n",
                    menorPreco, lojaComMenorPreco);
            precoService.adicionarPreco(produto, menorPreco, lojaComMenorPreco);
        } else {
            System.out.printf("  ✗ Nenhum preço válido encontrado para '%s'.%n", produto.getNome());
        }

        System.out.println();
    }

    private List<Produto> listarTodos() {
        try (Session session = HibernateUtil.getSessionFactory().openSession()) {
            return session.createQuery("FROM Produto ORDER BY nome", Produto.class).getResultList();
        }
    }
}
