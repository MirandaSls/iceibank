package br.pucminas.icei.iceibank.agencia.doispc;

/** Visao que o coordenador tem de cada participante: o voto recebido e se ja confirmou a decisao. */
public class VotoParticipante {

    public int agencia;
    public Operacao operacao;
    public String voto;
    public String motivo;
    public boolean confirmou;

    /** Construtor vazio usado pelo Jackson ao reler o estado do disco. */
    public VotoParticipante() {
    }

    /** Participante ainda sem voto. */
    public VotoParticipante(int agencia, Operacao operacao) {
        this.agencia = agencia;
        this.operacao = operacao;
    }
}
