package com.MiSistema.Modelos;

import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/** Pago a un proveedor de cuotas de compras a crédito (espejo de {@link Recibo} para cobros). */
@AllArgsConstructor
@NoArgsConstructor
@Data
public class Pago {
    private long pagid;

    @JsonFormat(pattern = "yyyy-MM-dd")
    private LocalDate pagfecha;

    private String pagnropago;     // nº de pago visible (1,2,3 o 001-001-0000012)
    private String pagsucursal;
    private long pagprvid;
    private String pagprvrazon;
    private String pagprvruc;
    private String pagmoneda;
    private double pagtotal;
    private String pagformapago;   // EFECTIVO / CHEQUE / TRANSFERENCIA / MIXTO
    private String pagobserva;

    private String pagestado;      // EMITIDO / ANULADO
    private String pagmotanul;
    private LocalDateTime pagfecanul;
    private Integer pagusuanul;

    private LocalDateTime pagcreated;
    private Integer pagusucrea;

    private List<PagoDetalle> detalle;
    private List<PagoMedio> medios;

    // Solo lectura (grilla): formas distintas usadas en el pago (ej. "EFECTIVO,TRANSFERENCIA").
    private String pagformasdet;
}
