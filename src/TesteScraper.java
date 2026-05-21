import domain.Produto;
import service.ProdutoScraper;

void main() throws Exception {
    String url = "https://www.magazineluiza.com.br/smartphone-samsung-a07-128gb-preto-4gb-ram-tela-67-cam-dupla-selfie-8mp/p/240466500/te/ga07/";

    System.out.println("=== Teste do ProdutoScraper ===");
    System.out.println("URL: " + url);
    System.out.println();

    ProdutoScraper scraper = new ProdutoScraper();
    Produto produto = scraper.buscarProduto(url);

    System.out.println();
    System.out.println("=== Resultado ===");
    System.out.println("SKU:       " + produto.getSku());
    System.out.println("Nome:      " + produto.getNome());
    System.out.println("Marca:     " + produto.getMarca());
    System.out.printf ("Preço:     R$ %.2f%n", produto.getPreco());
    System.out.println("Descrição: " + produto.getDescricao().substring(0, Math.min(150, produto.getDescricao().length())));
}
