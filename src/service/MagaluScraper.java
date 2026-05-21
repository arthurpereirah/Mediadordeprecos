package service;

import domain.Produto;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.json.JSONArray;
import org.json.JSONObject;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Scraper responsável por buscar dados de produtos na Magazine Luiza.
 * Utiliza duas estratégias:
 * 1. JSON-LD (dados estruturados embutidos na página) — mais confiável
 * 2. Seletores CSS como fallback
 */
public class MagaluScraper {

    private static final String USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) " +
            "AppleWebKit/537.36 (KHTML, like Gecko) " +
            "Chrome/124.0.0.0 Safari/537.36";

    /**
     * Busca os dados de um produto na Magazine Luiza a partir da URL
     * e retorna um objeto Produto preenchido, pronto para ser persistido.
     *
     * @param url URL completa do produto na Magazine Luiza
     * @return Produto preenchido com os dados extraídos
     * @throws Exception se a página não puder ser acessada ou os dados não forem encontrados
     */
    public Produto buscarProduto(String url) throws Exception {
        System.out.println("Acessando: " + url);

        Document doc = Jsoup.connect(url)
                .userAgent(USER_AGENT)
                .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
                .header("Accept-Language", "pt-BR,pt;q=0.9,en-US;q=0.8")
                .header("Accept-Encoding", "gzip, deflate, br")
                .header("Connection", "keep-alive")
                .referrer("https://www.google.com/")
                .timeout(20_000)
                .get();

        // Estratégia 1: JSON-LD (mais robusto, independe de seletores CSS)
        Produto produto = tentarJsonLd(doc, url);
        if (produto != null) {
            return produto;
        }

        // Estratégia 2: Seletores CSS como fallback
        System.out.println("JSON-LD não encontrado. Tentando seletores CSS...");
        return extrairPorSeletores(doc, url);
    }

    // -------------------------------------------------------------------------
    // Estratégia 1: JSON-LD
    // -------------------------------------------------------------------------

    private Produto tentarJsonLd(Document doc, String url) {
        for (Element script : doc.select("script[type='application/ld+json']")) {
            try {
                String json = script.data().trim();

                // Pode ser um objeto ou um array
                if (json.startsWith("[")) {
                    JSONArray arr = new JSONArray(json);
                    for (int i = 0; i < arr.length(); i++) {
                        Produto p = extrairDeJsonObj(arr.getJSONObject(i), url);
                        if (p != null) return p;
                    }
                } else {
                    Produto p = extrairDeJsonObj(new JSONObject(json), url);
                    if (p != null) return p;
                }
            } catch (Exception e) {
                // continua tentando outros scripts
            }
        }
        return null;
    }

    private Produto extrairDeJsonObj(JSONObject obj, String url) {
        String type = obj.optString("@type", "");
        if (!type.equalsIgnoreCase("Product")) return null;

        String sku  = obj.optString("sku", extrairSkuDaUrl(url));
        String nome = obj.optString("name", "").trim();

        // Marca
        String marca = "";
        if (obj.has("brand")) {
            Object brandVal = obj.get("brand");
            if (brandVal instanceof JSONObject brandObj) {
                marca = brandObj.optString("name", "").trim();
            } else {
                marca = brandVal.toString().trim();
            }
        }

        // Descrição
        String descricao = obj.optString("description", nome).trim();
        if (descricao.isBlank()) descricao = nome;

        // Preço via offers
        Float preco = 0.0f;
        if (obj.has("offers")) {
            Object offersVal = obj.get("offers");
            JSONObject oferta = null;
            if (offersVal instanceof JSONObject offersObj) {
                oferta = offersObj;
            } else if (offersVal instanceof JSONArray offersArr && !offersArr.isEmpty()) {
                oferta = offersArr.getJSONObject(0);
            }
            if (oferta != null) {
                preco = (float) oferta.optDouble("price", 0.0);
            }
        }

        if (nome.isBlank()) return null; // dados insuficientes
        return new Produto(sku, nome, marca, descricao, preco);
    }

    // -------------------------------------------------------------------------
    // Estratégia 2: Seletores CSS
    // -------------------------------------------------------------------------

    private Produto extrairPorSeletores(Document doc, String url) {
        String sku = extrairSkuDaUrl(url);

        // Nome
        String nome = "";
        for (String sel : new String[]{"h1", "[data-testid='heading-product-title']", ".header-product__title"}) {
            Element el = doc.selectFirst(sel);
            if (el != null && !el.text().isBlank()) {
                nome = el.text().trim();
                break;
            }
        }

        // Marca
        String marca = "";
        for (String sel : new String[]{"[data-testid='brand-name']", ".header-product__brand", "[itemprop='brand']"}) {
            Element el = doc.selectFirst(sel);
            if (el != null && !el.text().isBlank()) {
                marca = el.text().trim();
                break;
            }
        }

        // Descrição
        String descricao = nome;
        for (String sel : new String[]{"[data-testid='product-description']", ".description__container", "[itemprop='description']"}) {
            Element el = doc.selectFirst(sel);
            if (el != null && !el.text().isBlank()) {
                descricao = el.text().trim();
                // Limitar a 1024 chars (limite da coluna no BD)
                if (descricao.length() > 1000) descricao = descricao.substring(0, 1000) + "...";
                break;
            }
        }

        // Preço
        Float preco = 0.0f;
        for (String sel : new String[]{
                "[data-testid='price-value']",
                ".price-template__text",
                "[class*='price']",
                "[itemprop='price']"}) {
            Element el = doc.selectFirst(sel);
            if (el != null) {
                String raw = el.text().replaceAll("[^0-9,]", "").replace(",", ".");
                try {
                    preco = Float.parseFloat(raw);
                    break;
                } catch (NumberFormatException ignored) {}
            }
        }

        return new Produto(sku, nome, marca, descricao, preco);
    }

    // -------------------------------------------------------------------------
    // Utilitários
    // -------------------------------------------------------------------------

    /**
     * Extrai o SKU da URL da Magazine Luiza.
     * Padrão: /p/240466500/
     */
    private String extrairSkuDaUrl(String url) {
        Pattern pattern = Pattern.compile("/p/([0-9]+)/");
        Matcher matcher = pattern.matcher(url);
        if (matcher.find()) {
            return matcher.group(1);
        }
        return "SKU-DESCONHECIDO";
    }
}
