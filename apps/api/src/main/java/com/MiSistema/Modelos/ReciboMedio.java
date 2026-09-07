package com.MiSistema.Modelos;

import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDate;

/**
 * Medio de pago de un recibo (split). Persiste la forma + importe + el instrumento generado
 * (movimiento bancario / cheque de tercero / asiento de efectivo). Los campos {@code ch*}/{@code cbaid}
 * son de entrada (para crear el instrumento al cobrar) y no se persisten en recibo_medio.
 */
@AllArgsConstructor
@NoArgsConstructor
@Data
public class ReciboMedio {
    private long rmid;
    private long rmrecid;
    private String rmforma;      // EFECTIVO / TRANSFERENCIA / CHEQUE
    private double rmimporte;
    private Long rmmbaid;        // movimiento_bancario (transferencia)
    private Long rmchtid;        // cheque_tercero (cheque)
    private Long rmefid;         // efectivo (efectivo)

    // ---- Datos de entrada del instrumento (no se persisten en recibo_medio) ----
    // Transferencia:
    private Long cbaid;          // cuenta bancaria destino
    private String concepto;     // concepto del movimiento / efectivo
    private String referencia;   // referencia externa del movimiento (mbarefext)
    private String contraparte;  // contraparte del movimiento (mbacontrapar)

    // Cheque de tercero:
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
