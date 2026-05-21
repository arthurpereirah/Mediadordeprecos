import domain.Produto;
import infra.HibernateUtil;
import service.BuscaService;
import service.CrawlerService;
import service.LinkService;
import service.PrecoService;
import service.ProdutoScraper;
import service.ProdutoService;
import service.ServiceInterface;

void main() {
    ProdutoService service = new ProdutoService();

    try {
        boolean menuAtivo = true;
        while (menuAtivo) {
            int opcaoSelecionada = menu();
            switch (opcaoSelecionada) {
                case 1:
                    adicionarProduto(service, new LinkService());
                    break;
                case 2:
                    listarProdutos(service);
                    break;
                case 3:
                    editarProdutos(service, new LinkService());
                    break;
                case 4:
                    deletarProdutos(service);
                    break;
                case 5:
                    adicionarPreco(service, new PrecoService());
                    break;
                case 6:
                    verHistoricoPrecos(service, new PrecoService());
                    break;
                case 7:
                    executarCrawler();
                    break;
                case 0:
                    menuAtivo = false;
                    break;
            }
        }
    } finally {
        HibernateUtil.shutdown();
    }
}

public void adicionarProduto(ServiceInterface service, LinkService linkService) {
    String sku = IO.readln("Digite a SKU do produto: ");
    String nome = IO.readln("Digite o nome do produto: ");
    String marca = IO.readln("Digite a marca do produto: ");
    String descricao = IO.readln("Digite a descricao do produto: ");
    Float preco = Float.parseFloat(IO.readln("Digite o preco do produto: "));

    Produto produto = new Produto(sku, nome, marca, descricao, preco);
    service.add(produto);

    boolean adicionarMais = true;
    while (adicionarMais) {
        String resposta = IO.readln("\nDeseja adicionar um link de loja para este produto? (s/n): ");
        if (resposta.equalsIgnoreCase("s")) {
            String loja = IO.readln("Nome da loja (ex: Amazon, Kabum, Magalu): ");
            String url  = IO.readln("URL do produto nesta loja: ");
            linkService.adicionarLink(produto, loja, url);
        } else {
            adicionarMais = false;
        }
    }
}

public void listarProdutos(ServiceInterface service) {
    service.list();
}

public void editarProdutos(ServiceInterface service, LinkService linkService) {
    System.out.println("Atualmente temos os seguintes produtos cadastrados: ");
    service.list();
    int indice = Integer.parseInt(IO.readln("Digite o indice do produto que deseja editar: "));

    Produto produto = (Produto) service.findByIndex(indice);
    produto.setSku(IO.readln("Informe o novo SKU do produto: "));
    produto.setNome(IO.readln("Informe o novo nome do produto: "));
    produto.setDescricao(IO.readln("Informe a nova descricao do produto: "));
    produto.setMarca(IO.readln("Informe a nova marca do produto: "));
    produto.setPreco(Float.parseFloat(IO.readln("Informe o novo preco do produto: ")));

    service.edit(produto, produto.getId());

    String resposta = IO.readln("\nDeseja gerenciar (adicionar/remover) os links de loja deste produto? (s/n): ");
    if (resposta.equalsIgnoreCase("s")) {
        boolean alterou = gerenciarLinks(produto, linkService);
        if (alterou) {
            new service.CrawlerService().executarParaProduto(produto);
        }
    }
}

private boolean gerenciarLinks(Produto produto, LinkService linkService) {
    boolean submenuAtivo = true;
    boolean houveAlteracao = false;
    while (submenuAtivo) {
        System.out.println("\n--- Links de: " + produto.getNome() + " ---");
        linkService.exibirLinks(produto);
        System.out.println("a = Adicionar link");
        System.out.println("r = Remover link");
        System.out.println("0 = Voltar ao menu principal");
        String opcao = IO.readln("Opção: ");

        switch (opcao.toLowerCase()) {
            case "a" -> {
                String loja = IO.readln("Nome da loja (ex: Amazon, Kabum, Magalu): ");
                String url  = IO.readln("URL do produto nesta loja: ");
                linkService.adicionarLink(produto, loja, url);
                houveAlteracao = true;
            }
            case "r" -> {
                try {
                    int idx = Integer.parseInt(IO.readln("Índice do link a remover: "));
                    linkService.removerLink(produto, idx);
                    houveAlteracao = true;
                } catch (NumberFormatException e) {
                    System.out.println("Índice inválido.");
                }
            }
            case "0" -> submenuAtivo = false;
            default  -> System.out.println("Opção inválida.");
        }
    }
    return houveAlteracao;
}

public void deletarProdutos(ServiceInterface service) {
    System.out.println("Atualmente temos os seguintes produtos cadastrados: ");
    service.list();
    int indice = Integer.parseInt(IO.readln("Digite o indice do produto que deseja deletar: "));
    Produto produto = (Produto) service.findByIndex(indice);
    service.remove(produto);
}

public void adicionarPreco(ServiceInterface service, PrecoService precoService) {
    System.out.println("Atualmente temos os seguintes produtos cadastrados: ");
    service.list();
    int indice = Integer.parseInt(IO.readln("Digite o indice do produto para adicionar um preço: "));
    Produto produto = (Produto) service.findByIndex(indice);
    Float novoPreco = Float.parseFloat(IO.readln("Digite o novo preço (R$): "));
    precoService.adicionarPreco(produto, novoPreco);
}

public void verHistoricoPrecos(ServiceInterface service, PrecoService precoService) {
    System.out.println("Atualmente temos os seguintes produtos cadastrados: ");
    service.list();
    int indice = Integer.parseInt(IO.readln("Digite o indice do produto para ver o histórico de preços: "));
    Produto produto = (Produto) service.findByIndex(indice);
    precoService.listarHistorico(produto);
}







public void executarCrawler() {
    System.out.println("Iniciando crawler de preços...");
    CrawlerService crawler = new CrawlerService();
    crawler.executar();
}


public Integer menu() {
    System.out.println("Digite a opção desejada: ");
    System.out.println("1  = Adicionar um novo produto");
    System.out.println("2  = Listar os produtos");
    System.out.println("3  = Editar um produto");
    System.out.println("4  = Deletar um produto");
    System.out.println("5  = Adicionar preço a um produto");
    System.out.println("6  = Ver histórico de preços de um produto");
    System.out.println("7  = Executar crawler (busca menor preço em todas as lojas)");
    System.out.println("0  = Sair");

    int opcao = Integer.parseInt(IO.readln());
    return opcao;
}

