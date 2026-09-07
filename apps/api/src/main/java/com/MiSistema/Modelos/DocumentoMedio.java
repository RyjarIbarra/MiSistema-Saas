package com.MiSistema.Modelos;

import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDate;

/**
 * Medio de cobro de una venta a CONTADO (split), ligado al documento (sin recibo ni cuota).
 * Persiste la forma + importe + el instrumento creado (movimiento bancario / cheque de tercero /
 * efectivo). Los campos de entrada ({@code ch*}/{@code cbaid}) sirven para crear el instrumento.
 */
@AllArgsConstructor
@NoArgsConstructor
@Data
public class DocumentoMedio {
    private long dmid;
    private long dmdocid;
    private String dmforma;      // EFECTIVO / TRANSFERENCIA / CHEQUE
    private double dmimporte;
    private Long dmmbaid;        // movimiento_bancario (transferencia)
    private Long dmchtid;        // cheque_tercero (cheque)
    private Long dmefid;         // efectivo (efectivo)

    // ---- Datos de entrada del instrumento (no se persisten en documento_medio) ----
    private Long cbaid;          // cuenta bancaria (transferencia)
    private String referencia;   // referencia externa del movimiento (mbarefext)
    private String contraparte;  // contraparte del movimiento (mbacontrapar)

    private Long chbanid;
    private String chnumero;
    private String chcuenta;
    private String chlibrador;
    private String chlibruc;
    private boolean chdiferido;

    @JsonFormat(pattern = "yyyy-MM-dd")
    private LocalDate chfecemi;

    @JsonFormat(pattern = "yyyy-MM-dd")
    private LocalDate chfecpago;
}
