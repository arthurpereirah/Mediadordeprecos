package service;

import com.microsoft.playwright.*;
import com.microsoft.playwright.options.LoadState;
import domain.Produto;
import org.json.JSONArray;
import org.json.JSONObject;

import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Scraper genérico para qualquer site de e-commerce.
 * Usa o Chrome real instalado + scripts anti-detecção + extração via JavaScript.
 *
 * Estratégias em cascata:
 *   1. JSON-LD (Schema.org Product)
 *   2. __NEXT_DATA__ (sites Next.js: Magalu, Americanas, etc.)
 *   3. Extração direta do DOM via JavaScript
 *
 * Se headless for bloqueado pelo site, abre o browser visível automaticamente.
 */
public class ProdutoScraper {

    private static final String USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) " +
            "AppleWebKit/537.36 (KHTML, like Gecko) " +
            "Chrome/133.0.0.0 Safari/537.36";

    private static final String CHROME_PATH =
            "C:\\Program Files\\Google\\Chrome\\Application\\chrome.exe";

    // Script que esconde sinais de automação do navegador
    private static final String STEALTH_SCRIPT = """
            Object.defineProperty(navigator, 'webdriver', {get: () => undefined});
            Object.defineProperty(navigator, 'plugins', {get: () => [1, 2, 3, 4, 5]});
            Object.defineProperty(navigator, 'languages', {get: () => ['pt-BR', 'pt', 'en-US']});
            window.chrome = { runtime: {}, loadTimes: () => {}, csi: () => {}, app: {} };
            """;

    // -------------------------------------------------------------------------
    // Ponto de entrada público
    // -------------------------------------------------------------------------

    public Produto buscarProduto(String url) throws Exception {
        System.out.println("Abrindo navegador para: " + url);
        System.out.println("Aguarde...");

        // Estratégia 0: tenta usar o Chrome já aberto (mais confiável — sem detecção)
        Produto p = tentarViaChromeAberto(url);
        if (p != null && !p.getNome().isBlank() && !p.getNome().contains("possível acessar")) {
            return p;
        }

        // Estratégia fallback: lança Chrome novo headless
        p = tentarBusca(url, true);
        if (p != null && !p.getNome().isBlank() && !p.getNome().contains("possível acessar")) {
            return p;
        }

        // Última tentativa: Chrome novo visível
        System.out.println("[Aviso] Site bloqueou o modo silencioso. Abrindo navegador visível...");
        p = tentarBusca(url, false);
        return (p != null) ? p : new Produto(extrairSkuDaUrl(url), "Produto não encontrado", "", "", 0.0f);
    }

    /**
     * Tenta conectar ao Chrome já aberto via CDP (porta 9222).
     * Para usar: feche o Chrome normalmente, depois abra com:
     *   chrome.exe --remote-debugging-port=9222
     * OU use a opção 8 do menu que abre o Chrome automaticamente.
     */
    private Produto tentarViaChromeAberto(String url) {
        try (Playwright playwright = Playwright.create()) {
            Browser browser = playwright.chromium().connectOverCDP("http://localhost:9222");
            BrowserContext context = browser.contexts().isEmpty()
                    ? browser.newContext() : browser.contexts().get(0);
            Page page = context.newPage();
            page.navigate(url, new Page.NavigateOptions().setTimeout(30_000));
            try {
                page.waitForSelector("h1", new Page.WaitForSelectorOptions().setTimeout(15_000));
            } catch (PlaywrightException ignored) { }
            page.waitForTimeout(3_000);

            Produto p = tentarJsonLd(page, url);
            if (p != null && !p.getNome().isBlank()) {
                System.out.println("Dados obtidos via Chrome já aberto + JSON-LD.");
                return p;
            }
            p = tentarNextData(page, url);
            if (p != null && !p.getNome().isBlank()) {
                System.out.println("Dados obtidos via Chrome já aberto + __NEXT_DATA__.");
                return p;
            }
            return extrairViaDom(page, url);
        } catch (Exception e) {
            // Chrome não está aberto com --remote-debugging-port=9222, tudo bem
            return null;
        }
    }



    // -------------------------------------------------------------------------
    // Tentativa de busca com Playwright
    // -------------------------------------------------------------------------

    // Diretório para salvar perfil do Chrome entre execuções (cookies, histórico, etc.)
    private static final String CHROME_PROFILE_DIR =
            System.getProperty("user.home") + "\\AppData\\Local\\ProdutoScraperProfile";

    private Produto tentarBusca(String url, boolean headless) {
        try (Playwright playwright = Playwright.create()) {
            BrowserType.LaunchOptions launch = new BrowserType.LaunchOptions()
                    .setHeadless(headless)
                    .setExecutablePath(java.nio.file.Path.of(CHROME_PATH))
                    .setArgs(List.of(
                            "--disable-blink-features=AutomationControlled",
                            "--no-sandbox",
                            "--disable-dev-shm-usage",
                            "--disable-infobars",
                            "--window-size=1920,1080",
                            "--start-maximized"
                    ));

            // Usa contexto persistente (salva cookies entre execuções — parece usuário real)
            BrowserContext context = playwright.chromium().launchPersistentContext(
                    java.nio.file.Path.of(CHROME_PROFILE_DIR),
                    new BrowserType.LaunchPersistentContextOptions()
                            .setHeadless(headless)
                            .setExecutablePath(java.nio.file.Path.of(CHROME_PATH))
                            .setUserAgent(USER_AGENT)
                            .setViewportSize(1920, 1080)
                            .setLocale("pt-BR")
                            .setTimezoneId("America/Sao_Paulo")
                            .setArgs(List.of(
                                    "--disable-blink-features=AutomationControlled",
                                    "--no-sandbox",
                                    "--disable-dev-shm-usage",
                                    "--disable-infobars",
                                    "--window-size=1920,1080"
                            ))
                            .setExtraHTTPHeaders(java.util.Map.of(
                                    "Accept-Language", "pt-BR,pt;q=0.9,en-US;q=0.8",
                                    "Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,image/avif,image/webp,*/*;q=0.8"
                            ))
            );

            try {
                context.addInitScript(STEALTH_SCRIPT);
                Page page = context.newPage();

                // Simula navegação humana: vai ao Google antes de acessar o site
                try {
                    String dominio = extrairDominio(url);
                    System.out.println("Simulando navegação natural...");
                    page.navigate("https://www.google.com", new Page.NavigateOptions().setTimeout(15_000));
                    page.waitForTimeout(1_500);
                    // Acessa a homepage do site (cria cookies de sessão)
                    page.navigate(dominio, new Page.NavigateOptions().setTimeout(20_000));
                    page.waitForTimeout(2_000);
                } catch (Exception ignored) { }

                // Agora acessa o produto
                System.out.println("Acessando página do produto...");
                page.navigate(url, new Page.NavigateOptions().setTimeout(30_000));

                // Aguarda h1 aparecer
                try {
                    page.waitForSelector("h1", new Page.WaitForSelectorOptions().setTimeout(15_000));
                } catch (PlaywrightException ignored) { }

                page.waitForTimeout(3_000);

                // Estratégia 1: JSON-LD
                Produto p = tentarJsonLd(page, url);
                if (p != null && !p.getNome().isBlank()) {
                    System.out.println("Dados obtidos via JSON-LD.");
                    return p;
                }

                // Estratégia 2: __NEXT_DATA__
                p = tentarNextData(page, url);
                if (p != null && !p.getNome().isBlank()) {
                    System.out.println("Dados obtidos via __NEXT_DATA__ (Next.js).");
                    return p;
                }

                // Estratégia 3: DOM via JS
                System.out.println("Usando extração direta do DOM...");
                return extrairViaDom(page, url);

            } finally {
                context.close();
            }
        } catch (Exception e) {
            System.err.println("Erro: " + e.getMessage());
            return null;
        }
    }



    // -------------------------------------------------------------------------
    // Estratégia 1: JSON-LD
    // -------------------------------------------------------------------------

    private Produto tentarJsonLd(Page page, String url) {
        try {
            Object raw = page.evaluate("""
                () => {
                    const scripts = [...document.querySelectorAll('script[type="application/ld+json"]')];
                    return JSON.stringify(
                        scripts.map(s => { try { return JSON.parse(s.textContent); } catch(e) { return null; } })
                               .filter(Boolean)
                    );
                }
            """);
            if (raw == null) return null;

            JSONArray all = new JSONArray(raw.toString());
            for (int i = 0; i < all.length(); i++) {
                Object item = all.get(i);
                Produto p;
                if (item instanceof JSONArray arr) {
                    for (int j = 0; j < arr.length(); j++) {
                        p = extrairDeJsonObj(arr.getJSONObject(j), url);
                        if (p != null) return p;
                    }
                } else if (item instanceof JSONObject obj) {
                    if (obj.has("@graph")) {
                        JSONArray graph = obj.getJSONArray("@graph");
                        for (int j = 0; j < graph.length(); j++) {
                            p = extrairDeJsonObj(graph.getJSONObject(j), url);
                            if (p != null) return p;
                        }
                    } else {
                        p = extrairDeJsonObj(obj, url);
                        if (p != null) return p;
                    }
                }
            }
        } catch (Exception ignored) { }
        return null;
    }

    private Produto extrairDeJsonObj(JSONObject obj, String url) {
        if (!obj.optString("@type", "").equalsIgnoreCase("Product")) return null;

        String sku  = obj.optString("sku", obj.optString("productID", extrairSkuDaUrl(url)));
        String nome = obj.optString("name", "").trim();

        String marca = "";
        if (obj.has("brand")) {
            Object b = obj.get("brand");
            marca = (b instanceof JSONObject bo) ? bo.optString("name", "").trim() : b.toString().trim();
        }

        String descricao = obj.optString("description", nome).trim();
        if (descricao.isBlank()) descricao = nome;
        if (descricao.length() > 1000) descricao = descricao.substring(0, 1000) + "...";

        Float preco = 0.0f;
        if (obj.has("offers")) {
            Object offersRaw = obj.get("offers");
            JSONObject oferta = null;
            if (offersRaw instanceof JSONObject oj) oferta = oj;
            else if (offersRaw instanceof JSONArray oa && !oa.isEmpty()) oferta = oa.getJSONObject(0);
            if (oferta != null) preco = parsePreco(oferta.optString("price", "0"));
        }

        if (nome.isBlank()) return null;
        return new Produto(sku.isBlank() ? extrairSkuDaUrl(url) : sku, nome, marca, descricao, preco);
    }

    // -------------------------------------------------------------------------
    // Estratégia 2: __NEXT_DATA__ (Next.js)
    // -------------------------------------------------------------------------

    private Produto tentarNextData(Page page, String url) {
        try {
            Object raw = page.evaluate(
                    "() => { try { return JSON.stringify(window.__NEXT_DATA__); } catch(e) { return null; } }");
            if (raw == null) return null;

            JSONObject nextData = new JSONObject(raw.toString());
            JSONObject props    = nextData.optJSONObject("props");
            if (props == null) return null;
            JSONObject pageProps = props.optJSONObject("pageProps");
            if (pageProps == null) return null;

            JSONObject product = null;
            for (String key : List.of("product", "produto", "item", "data", "productData", "initialData")) {
                Object val = pageProps.opt(key);
                if (val instanceof JSONObject jo) { product = jo; break; }
            }
            if (product == null) return null;

            String sku  = product.optString("sku", product.optString("id", extrairSkuDaUrl(url)));
            String nome = product.optString("title", product.optString("name", product.optString("nome", ""))).trim();

            String marca = "";
            Object brandRaw = product.opt("brand");
            if (brandRaw instanceof JSONObject bjo) marca = bjo.optString("name", "").trim();
            else if (brandRaw instanceof String bs) marca = bs.trim();

            String descricao = product.optString("description", product.optString("descricao", nome)).trim();
            if (descricao.isBlank()) descricao = nome;
            if (descricao.length() > 1000) descricao = descricao.substring(0, 1000) + "...";

            Float preco = 0.0f;
            for (String key : List.of("price", "preco", "salePrice", "bestPrice", "currentPrice", "sellingPrice")) {
                Object val = product.opt(key);
                if (val != null) { preco = parsePreco(val.toString()); if (preco > 0) break; }
            }

            if (nome.isBlank()) return null;
            return new Produto(sku.isBlank() ? extrairSkuDaUrl(url) : sku, nome, marca, descricao, preco);
        } catch (Exception e) {
            return null;
        }
    }

    // -------------------------------------------------------------------------
    // Estratégia 3: Extração direta do DOM via JavaScript
    // -------------------------------------------------------------------------

    private Produto extrairViaDom(Page page, String url) {
        String nome = avaliarString(page, """
            () => {
                const candidates = [
                    document.querySelector('[data-testid="heading-product-title"]'),
                    document.querySelector('[data-testid*="product-title"]'),
                    document.querySelector('[data-testid*="title"]'),
                    document.querySelector('h1'),
                    document.querySelector('[itemprop="name"]')
                ];
                for (const el of candidates) {
                    if (el && el.innerText?.trim()) return el.innerText.trim();
                }
                return document.title?.trim() || '';
            }
        """);

        String precoStr = avaliarString(page, """
            () => {
                const selectors = [
                    '[data-testid="price-value"]',
                    '[data-testid*="price"]',
                    '[itemprop="price"]',
                    '[class*="price-value"]',
                    '[class*="priceValue"]',
                    '[class*="Price"]:not([class*="Old"]):not([class*="From"]):not([class*="install"])',
                    '[class*="price"]:not([class*="old"]):not([class*="from"]):not([class*="install"])',
                    '[class*="preco"]:not([class*="antigo"])',
                    '[class*="valor"]'
                ];
                for (const sel of selectors) {
                    const el = document.querySelector(sel);
                    if (el) {
                        const val = el.getAttribute('content') || el.innerText?.trim();
                        if (val && /\\d/.test(val)) return val;
                    }
                }
                const match = document.body.innerText.match(/R\\$\\s*[\\d.,]+/);
                return match ? match[0] : '0';
            }
        """);

        String descricao = avaliarString(page, """
            () => {
                const candidates = [
                    document.querySelector('[data-testid="description-content"]'),
                    document.querySelector('[data-testid*="description"]'),
                    document.querySelector('[class*="description"]'),
                    document.querySelector('[itemprop="description"]'),
                    document.querySelector('meta[name="description"]'),
                    document.querySelector('meta[property="og:description"]')
                ];
                for (const el of candidates) {
                    const text = el?.getAttribute?.('content') || el?.innerText?.trim();
                    if (text && text.length > 5) return text.trim();
                }
                return '';
            }
        """);

        String marca = avaliarString(page, """
            () => {
                const candidates = [
                    document.querySelector('[itemprop="brand"] [itemprop="name"]'),
                    document.querySelector('[itemprop="brand"]'),
                    document.querySelector('meta[property="product:brand"]'),
                    document.querySelector('[data-testid*="brand"]')
                ];
                for (const el of candidates) {
                    const text = el?.getAttribute?.('content') || el?.innerText?.trim();
                    if (text && text.trim()) return text.trim();
                }
                return '';
            }
        """);

        String sku = extrairSkuDaUrl(url);
        if (nome == null || nome.isBlank()) nome = "Produto sem nome";
        if (descricao == null || descricao.isBlank()) descricao = nome;
        if (marca == null) marca = "";
        if (descricao.length() > 1000) descricao = descricao.substring(0, 1000) + "...";

        Float preco = parsePreco(precoStr != null ? precoStr : "0");
        return new Produto(sku, nome.trim(), marca.trim(), descricao.trim(), preco);
    }

    private String avaliarString(Page page, String js) {
        try {
            Object result = page.evaluate(js);
            return result != null ? result.toString() : "";
        } catch (Exception e) {
            return "";
        }
    }

    // -------------------------------------------------------------------------
    // Utilitários
    // -------------------------------------------------------------------------

    /** Extrai o domínio raiz de uma URL (ex: https://www.magalu.com.br). */
    private String extrairDominio(String url) {
        try {
            java.net.URI uri = new java.net.URI(url);
            return uri.getScheme() + "://" + uri.getHost();
        } catch (Exception e) {
            return "https://www.magazineluiza.com.br";
        }
    }

    private String extrairSkuDaUrl(String url) {
        List<Pattern> patterns = List.of(
                Pattern.compile("/p/([A-Za-z0-9]{5,})/"),
                Pattern.compile("/dp/([A-Z0-9]{10})"),
                Pattern.compile("[?&](?:sku|id|pid|productId)=([A-Za-z0-9-]+)"),
                Pattern.compile("/produto[s]?/([A-Za-z0-9-]{4,})"),
                Pattern.compile("/([0-9]{6,})[/?#]"),
                Pattern.compile("-([0-9]{5,})[/?.]")
        );
        for (Pattern p : patterns) {
            Matcher m = p.matcher(url);
            if (m.find()) return m.group(1);
        }
        return "SKU-" + String.format("%08X", Math.abs(url.hashCode()));
    }

    private Float parsePreco(String texto) {
        if (texto == null || texto.isBlank()) return 0.0f;
        Matcher br = Pattern.compile("(\\d{1,3}(?:\\.\\d{3})*,\\d{1,2})").matcher(texto);
        if (br.find()) {
            try { return Float.parseFloat(br.group(1).replace(".", "").replace(",", ".")); }
            catch (NumberFormatException ignored) { }
        }
        Matcher us = Pattern.compile("(\\d{1,3}(?:,\\d{3})*\\.\\d{1,2})").matcher(texto);
        if (us.find()) {
            try { return Float.parseFloat(us.group(1).replace(",", "")); }
            catch (NumberFormatException ignored) { }
        }
        Matcher simple = Pattern.compile("(\\d+)[.,](\\d{1,2})").matcher(texto);
        if (simple.find()) {
            try { return Float.parseFloat(simple.group(1) + "." + simple.group(2)); }
            catch (NumberFormatException ignored) { }
        }
        return 0.0f;
    }
}
