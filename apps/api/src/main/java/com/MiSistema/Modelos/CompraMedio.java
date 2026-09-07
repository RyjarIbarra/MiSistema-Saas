package com.MiSistema.Modelos;

import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDate;

/**
 * Medio de pago de una compra a CONTADO (split), ligado a la compra (sin pago ni cuota).
 * Persiste la forma + importe + el instrumento creado (movimiento bancario egreso / cheque propio /
 * efectivo egreso). Los campos de entrada sirven para crear el instrumento y no se persisten.
 */
@AllArgsConstructor
@NoArgsConstructor
@Data
public class CompraMedio {
    private long cmid;
    private long cmcompraid;
    private String cmforma;      // EFECTIVO / TRANSFERENCIA / CHEQUE
    private double cmimporte;
    private Long cmmbaid;        // movimiento_bancario (transferencia egreso)
    private Long cmchpid;        // cheque_propio (cheque emitido)
    private Long cmefid;         // efectivo (egreso)

    // ---- Datos de entrada del instrumento (no se persisten en compra_medio) ----
    private Long cbaid;          // cuenta bancaria (transferencia / cuenta del cheque)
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
