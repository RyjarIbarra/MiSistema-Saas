package com.MiSistema.Modelos;

import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDate;

/**
 * Medio de pago de un pago (split). Persiste la forma + importe + el instrumento generado
 * (movimiento bancario egreso / cheque propio emitido / asiento de efectivo). Los campos de entrada
 * ({@code cbaid}, {@code chqid}, {@code fec*}) sirven para crear el instrumento y no se persisten.
 */
@AllArgsConstructor
@NoArgsConstructor
@Data
public class PagoMedio {
    private long pmid;
    private long pmpagid;
    private String pmforma;      // EFECTIVO / TRANSFERENCIA / CHEQUE
    private double pmimporte;
    private Long pmmbaid;        // movimiento_bancario (transferencia egreso)
    private Long pmchpid;        // cheque_propio (cheque emitido)
    private Long pmefid;         // efectivo (egreso)

    // ---- Datos de entrada del instrumento (no se persisten en pago_medio) ----
    // Transferencia:
    private Long cbaid;          // cuenta bancaria de origen
    private String concepto;     // concepto del movimiento / efectivo
    private String referencia;   // referencia externa del movimiento (mbarefext)
    private String contraparte;  // contraparte del movimiento (mbacontrapar)

    // Cheque propio:
    private Long chqid;          // chequera
    private boolean diferido;

    @JsonFormat(pattern = "yyyy-MM-dd")
    private LocalDate fecemi;

    @JsonFormat(pattern = "yyyy-MM-dd")
    private LocalDate fecpago;
}
