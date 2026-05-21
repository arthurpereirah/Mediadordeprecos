package domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.Temporal;
import jakarta.persistence.TemporalType;
import java.util.Date;
import java.util.UUID;

@Entity
@Table(name = "preco")
public class Preco implements EntityInterface {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id", length = 36, nullable = false, updatable = false)
    private UUID id;

    @Temporal(TemporalType.TIMESTAMP)
    @Column(name = "data_atual", nullable = false)
    private Date dataAtual;

    @Column(name = "preco", nullable = false)
    private Float preco;

    /** Loja onde o preço foi encontrado. Nullable para compatibilidade com registros antigos. */
    @Column(name = "loja", length = 128)
    private String loja;

    @ManyToOne
    @JoinColumn(name = "produto_id")
    private Produto produto;

    public Preco() {
    }

    public Preco(Date dataAtual, Float preco, Produto produto) {
        this.dataAtual = dataAtual;
        this.preco = preco;
        this.produto = produto;
    }

    /** Construtor completo com loja — para registros do crawler. */
    public Preco(Date dataAtual, Float preco, String loja, Produto produto) {
        this.dataAtual = dataAtual;
        this.preco = preco;
        this.loja = loja;
        this.produto = produto;
    }

    public UUID getId() {
        return id;
    }

    public void setId(UUID id) {
        this.id = id;
    }

    public Date getDataAtual() {
        return dataAtual;
    }

    public void setDataAtual(Date dataAtual) {
        this.dataAtual = dataAtual;
    }

    public Float getPreco() {
        return preco;
    }

    public void setPreco(Float preco) {
        this.preco = preco;
    }

    public Produto getProduto() {
        return produto;
    }

    public void setProduto(Produto produto) {
        this.produto = produto;
    }

    public String getLoja() {
        return loja;
    }

    public void setLoja(String loja) {
        this.loja = loja;
    }
}
