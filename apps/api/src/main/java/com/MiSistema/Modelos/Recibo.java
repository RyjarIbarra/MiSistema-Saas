package com.MiSistema.Modelos;

import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/**
 * Recibo de cobro: comprobante interno del cobro de una o varias cuotas de facturas a crédito.
 * Al emitirse reduce el saldo de las cuotas cobradas; al anularse revierte.
 */
@AllArgsConstructor
@NoArgsConstructor
@Data
public class Recibo {
    private long recid;

    @JsonFormat(pattern = "yyyy-MM-dd")
    private LocalDate recfecha;

    private String recnrocobro;    // nº de cobro visible (1,2,3 o 001-001-0000012)
    private String recsucursal;    // establecimiento (sucest)
    private long reccliid;
    private String reclirazon;
    private String recliruc;

    private String recmoneda;
    private double rectotal;
    private String recformapago;   // EFECTIVO / CHEQUE / TRANSFERENCIA
    private String recobserva;

    private String recestado;      // EMITIDO / ANULADO
    private String recmotanul;
    private LocalDateTime recfecanul;
    private Integer recusuanul;

    private LocalDateTime reccreated;
    private Integer recusucrea;

    private List<ReciboDetalle> detalle;

    // Medios de pago (split): efectivo / transferencia / cheque.
    private List<ReciboMedio> medios;

    // Solo lectura (grilla): formas distintas usadas en el recibo, separadas por coma
    // (ej. "EFECTIVO,TRANSFERENCIA"). Se arma en list() desde recibo_medio; el front la
    // muestra en vez de "MIXTO". Null si el recibo no tiene medios (p. ej. anulado).
    private String recformasdet;
}
