package service;

import com.microsoft.playwright.*;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Serviço de busca multi-loja.
 *
 * Abre UMA sessão de browser, pesquisa o produto em cada loja e coleta
 * os primeiros resultados (até MAX_POR_LOJA) — capturando a primeira
 * ocorrência e seus diferentes modelos.
 *
 * Delay de 3 segundos entre cada navegação para não ser bloqueado.
 */
public class BuscaService {

    /** Resultado de busca: loja onde foi encontrado, URL do produto, nome e preço. */
    public record ResultadoBusca(String loja, String urlProduto, String nomeProduto, Float preco) {}

    /** Máximo de produtos coletados por loja em cada busca. */
    private static final int MAX_POR_LOJA = 5;

    /** Delay em ms entre navegações para evitar bloqueio por bot. */
    private static final int DELAY_MS = 5_000;

    public static final String CHROME_PATH =
            "C:\\Program Files\\Google\\Chrome\\Application\\chrome.exe";

    public static final String CHROME_PROFILE_DIR =
            System.getProperty("user.home") + "\\AppData\\Local\\ProdutoScraperBusca";

    public static final String USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) " +
            "AppleWebKit/537.36 (KHTML, like Gecko) Chrome/133.0.0.0 Safari/537.36";

    public static final String STEALTH_SCRIPT = """
            Object.defineProperty(navigator, 'webdriver', {get: () => undefined});
            Object.defineProperty(navigator, 'plugins',  {get: () => [1, 2, 3, 4, 5]});
            Object.defineProperty(navigator, 'languages',{get: () => ['pt-BR', 'pt', 'en-US']});
            window.chrome = { runtime: {}, loadTimes: () => {}, csi: () => {}, app: {} };
            """;

    // Lojas suportadas: nome → template de URL de busca (QUERY será substituído)
    private static final LinkedHashMap<String, String> LOJAS = new LinkedHashMap<>();
    static {
        LOJAS.put("Amazon",        "https://www.amazon.com.br/s?k=QUERY");
        LOJAS.put("Kabum",         "https://www.kabum.com.br/busca/QUERY");
        LOJAS.put("Magalu",        "https://www.magazineluiza.com.br/busca/QUERY/");
        LOJAS.put("Mercado Livre", "https://lista.mercadolivre.com.br/QUERY");
    }

    // -------------------------------------------------------------------------
    // Ponto de entrada público
    // -------------------------------------------------------------------------

    /**
     * Busca o produto em todas as lojas suportadas.
     * Para cada loja, coleta até MAX_POR_LOJA resultados (1ª ocorrência + modelos).
     * Aguarda DELAY_MS entre cada navegação para evitar bloqueio.
     *
     * @param termoBusca Termo de busca — pode ser parcial (ex: "Samsung A", "iPhone")
     * @return Lista com todos os resultados encontrados
     */
    public List<ResultadoBusca> buscarEmLojas(String termoBusca) {
        List<ResultadoBusca> resultados = new ArrayList<>();

        try (Playwright playwright = Playwright.create()) {
            BrowserContext context = playwright.chromium().launchPersistentContext(
                    java.nio.file.Path.of(CHROME_PROFILE_DIR),
                    new BrowserType.LaunchPersistentContextOptions()
                            .setHeadless(true)
                            .setExecutablePath(java.nio.file.Path.of(CHROME_PATH))
                            .setUserAgent(USER_AGENT)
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

            context.addInitScript(STEALTH_SCRIPT);

            for (Map.Entry<String, String> entrada : LOJAS.entrySet()) {
                String loja     = entrada.getKey();
                String template = entrada.getValue();

                System.out.printf("%n[%s] Pesquisando '%s'...%n", loja, termoBusca);
                Page page = context.newPage();

                try {
                    // ── Fase 1: página de resultados da loja ──────────────
                    String urlBusca = montarUrlBusca(template, termoBusca, loja);
                    page.navigate(urlBusca, new Page.NavigateOptions()
                            .setTimeout(25_000)
                            .setWaitUntil(com.microsoft.playwright.options.WaitUntilState.DOMCONTENTLOADED));
                    page.waitForTimeout(DELAY_MS); // aguarda renderização + delay anti-bot

                    // ── Fase 2: extrai até MAX_POR_LOJA URLs de produtos ──
                    page.waitForTimeout(1000); // tempo extra para renderizar
                    List<String> urlsProdutos = extrairVariosResultados(page);

                    if (urlsProdutos.isEmpty()) {
                        System.out.printf("  ✗ Nenhum produto encontrado em %s.%n", loja);
                        page.close();
                        continue;
                    }
                    System.out.printf("  -> %d produto(s) encontrado(s). Coletando detalhes...%n",
                            urlsProdutos.size());

                    // ── Fase 3: visita cada produto e extrai nome + preço ─
                    for (int idx = 0; idx < urlsProdutos.size(); idx++) {
                        String urlProduto = urlsProdutos.get(idx);
                        try {
                            page.navigate(urlProduto, new Page.NavigateOptions()
                                    .setTimeout(25_000)
                                    .setWaitUntil(com.microsoft.playwright.options.WaitUntilState.DOMCONTENTLOADED));
                            try {
                                page.waitForSelector("h1",
                                        new Page.WaitForSelectorOptions().setTimeout(12_000));
                            } catch (PlaywrightException ignored) { }

                            page.waitForTimeout(DELAY_MS); // delay anti-bot entre produtos

                            Map<String, String> detalhes = extrairDetalhesProduto(page);
                            String nome     = detalhes.getOrDefault("nome", "");
                            Float  preco    = parsePreco(detalhes.getOrDefault("preco", "0"));

                            if (preco > 0) {
                                resultados.add(new ResultadoBusca(loja, urlProduto, nome, preco));
                                System.out.printf("  [%d/%d] ✓ R$ %8.2f  %s%n",
                                        idx + 1, urlsProdutos.size(), preco, resumir(nome, 55));
                            } else {
                                System.out.printf("  [%d/%d] ✗ Preço não encontrado — %s%n",
                                        idx + 1, urlsProdutos.size(), resumir(urlProduto, 60));
                            }

                        } catch (Exception e) {
                            System.out.printf("  [%d/%d] ✗ Erro: %s%n",
                                    idx + 1, urlsProdutos.size(), e.getMessage());
                        }
                    }

                } catch (Exception e) {
                    System.out.printf("  ✗ Erro em %s: %s%n", loja, e.getMessage());
                } finally {
                    page.close();
                }
            }

            context.close();
        }

        return resultados;
    }

    // -------------------------------------------------------------------------
    // Extração de URLs da página de resultados
    // -------------------------------------------------------------------------

    /**
     * Extrai os primeiros MAX_POR_LOJA URLs de produtos na página de resultados.
     * Usa seletores específicos por loja e seletores genéricos como fallback.
     */
    private List<String> extrairVariosResultados(Page page) {
        try {
            Object resultado = page.evaluate("""
                () => {
                    const MAX = 5;
                    const seletores = [
                        // Amazon
                        '[data-component-type="s-search-result"] h2 a.a-link-normal',
                        // Kabum
                        'a.productLink',
                        // Magalu
                        '[data-testid="product-card-heading"] a',
                        'a[data-testid="product-card-image"]',
                        // Mercado Livre
                        '.poly-component__headline a',
                        '.ui-search-item__image-link',
                        // Casas Bahia e genérico
                        '[class*="product-card"] a[href]',
                        '[class*="ProductCard"] a[href]',
                        '[class*="productCard"] a[href]',
                        'article a[href]'
                    ];

                    const urls = [];
                    const vistos = new Set();

                    for (const sel of seletores) {
                        if (urls.length >= MAX) break;
                        const els = document.querySelectorAll(sel);
                        for (const el of els) {
                            if (urls.length >= MAX) break;
                            const href = el.href;
                            if (href
                                && href.startsWith('http')
                                && !href.includes('javascript:')
                                && !vistos.has(href)) {
                                vistos.add(href);
                                urls.push(href);
                            }
                        }
                    }
                    return JSON.stringify(urls);
                }
            """);

            if (resultado == null) return List.of();
            org.json.JSONArray arr = new org.json.JSONArray(resultado.toString());
            List<String> lista = new ArrayList<>();
            for (int i = 0; i < arr.length(); i++) lista.add(arr.getString(i));
            return lista;

        } catch (Exception e) {
            return List.of();
        }
    }

    // -------------------------------------------------------------------------
    // Extração de detalhes da página do produto
    // -------------------------------------------------------------------------

    /**
     * Extrai nome e preço da página do produto.
     * Tenta JSON-LD primeiro; se falhar, usa seletores DOM.
     */
    public static Map<String, String> extrairDetalhesProduto(Page page) {
        try {
            Object resultado = page.evaluate("""
                () => {
                    // Tenta JSON-LD primeiro (mais confiável)
                    const scripts = [...document.querySelectorAll('script[type="application/ld+json"]')];
                    for (const s of scripts) {
                        try {
                            const dados = JSON.parse(s.textContent);
                            const arr = Array.isArray(dados) ? dados : [dados];
                            for (const d of arr) {
                                if (d['@type'] === 'Product') {
                                    const nome   = d.name || '';
                                    const oferta = d.offers;
                                    const preco  = oferta?.price || oferta?.[0]?.price || '0';
                                    if (nome) return JSON.stringify({ nome, preco: String(preco) });
                                }
                            }
                        } catch(e) {}
                    }
                    // Tenta Next.js (__NEXT_DATA__)
                    try {
                        if (window.__NEXT_DATA__ && window.__NEXT_DATA__.props && window.__NEXT_DATA__.props.pageProps) {
                            const pp = window.__NEXT_DATA__.props.pageProps;
                            const p = pp.product || pp.produto || pp.item || pp.data || pp.productData || pp.initialData || pp.apolloState;
                            if (p) {
                                let nome = p.title || p.name || p.nome || '';
                                let preco = p.price || p.preco || p.salePrice || p.bestPrice || p.currentPrice || p.sellingPrice;
                                if (!nome && pp.apolloState) {
                                    // Pega chaves que comecem com Product:
                                    for(const k of Object.keys(pp.apolloState)) {
                                        if (k.startsWith('Product:')) {
                                            nome = pp.apolloState[k].title || pp.apolloState[k].name;
                                        }
                                    }
                                }
                                if (nome && preco) return JSON.stringify({ nome, preco: String(preco) });
                            }
                        }
                    } catch(e) {}
                    // Fallback: DOM
                    const h1   = document.querySelector('h1');
                    const nome = h1?.innerText?.trim() || document.title || '';
                    const precoSeletores = [
                        '.a-price .a-offscreen',
                        '.a-price',
                        '[data-testid="price-value"]',
                        '[itemprop="price"]',
                        '[class*="price-value"]',
                        '[class*="priceValue"]',
                        '[class*="Price"]:not([class*="Old"]):not([class*="install"])',
                        '[class*="price"]:not([class*="old"]):not([class*="install"])',
                        '[class*="preco"]:not([class*="antigo"])'
                    ];
                    for (const sel of precoSeletores) {
                        const el = document.querySelector(sel);
                        if (el) {
                            const val = el.getAttribute('content') || el.innerText?.trim();
                            if (val && /\\d/.test(val)) return JSON.stringify({ nome, preco: val });
                        }
                    }
                    const match = document.body.innerText.match(/R\\$\\s*[\\d.,]+/);
                    return JSON.stringify({ nome, preco: match ? match[0] : '0' });
                }
            """);
            if (resultado == null) return Map.of("nome", "", "preco", "0");
            org.json.JSONObject obj = new org.json.JSONObject(resultado.toString());
            return Map.of(
                    "nome",  obj.optString("nome", ""),
                    "preco", obj.optString("preco", "0")
            );
        } catch (Exception e) {
            return Map.of("nome", "", "preco", "0");
        }
    }

    // -------------------------------------------------------------------------
    // Utilitários
    // -------------------------------------------------------------------------

    /** Monta a URL de busca substituindo QUERY pelo termo codificado no padrão da loja. */
    private String montarUrlBusca(String template, String query, String loja) {
        String encoded = switch (loja) {
            case "Kabum", "Mercado Livre" ->
                    query.trim().replaceAll("\\s+", "-").toLowerCase();
            default ->
                    URLEncoder.encode(query.trim(), StandardCharsets.UTF_8);
        };
        return template.replace("QUERY", encoded);
    }

    /** Trunca uma String para exibição no console. */
    private String resumir(String s, int max) {
        if (s == null || s.isBlank()) return "(sem nome)";
        return s.length() > max ? s.substring(0, max) + "..." : s;
    }

    /** Converte texto de preço para Float, lidando com milhares e decimais. */
    public static Float parsePreco(String texto) {
        if (texto == null || texto.isBlank()) return 0.0f;
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("[0-9]+(?:[.,][0-9]+)*").matcher(texto);
        String melhor = "0";
        while (m.find()) melhor = m.group();
        if (melhor.equals("0")) return 0.0f;

        int lastComma = melhor.lastIndexOf(',');
        int lastDot = melhor.lastIndexOf('.');
        int decimalPos = Math.max(lastComma, lastDot);

        if (decimalPos == -1) {
            try { return Float.parseFloat(melhor); } catch(Exception e) { return 0.0f; }
        }

        String intPart = melhor.substring(0, decimalPos).replaceAll("[.,]", "");
        String decPart = melhor.substring(decimalPos + 1);

        if (decPart.length() == 3) {
            intPart += decPart;
            decPart = "00";
        }
        try {
            return Float.parseFloat(intPart + "." + decPart);
        } catch (Exception e) {
            return 0.0f;
        }
    }
}
