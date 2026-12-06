package br.pucminas.icei.iceibank.agencia.doispc;

import java.util.ArrayList;
import java.util.List;

/**
 * Estado de uma transacao do ponto de vista do coordenador. Campos publicos para o Jackson; toda
 * alteracao acontece sob o lock da {@code EstadoAgencia} e e seguida de {@code salvar()}.
 */
public class Coordenacao {

    public static final String PREPARANDO = "PREPARANDO";
    public static final String DECIDIDA = "DECIDIDA";
    public static final String CONCLUIDA = "CONCLUIDA";

    public static final String COMMIT = "COMMIT";
    public static final String ABORT = "ABORT";

    public String txId;
    public String estado;
    public String decisao;
    public List<VotoParticipante> participantes = new ArrayList<>();

    /** Construtor vazio usado pelo Jackson ao reler o estado do disco. */
    public Coordenacao() {
    }

    /** Transacao recem-criada, ainda na fase 1. */
    public static Coordenacao nova(String txId, List<VotoParticipante> participantes) {
        Coordenacao c = new Coordenacao();
        c.txId = txId;
        c.estado = PREPARANDO;
        c.participantes = new ArrayList<>(participantes);
        return c;
    }
}
