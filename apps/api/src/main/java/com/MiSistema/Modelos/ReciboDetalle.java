package com.MiSistema.Modelos;

import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDate;

/** Línea de un recibo: importe aplicado a una cuota (documento_cuota). */
@AllArgsConstructor
@NoArgsConstructor
@Data
public class ReciboDetalle {
    private long rdid;
    private long rdrecid;
    private long rdcuoid;      // documento_cuota.dcuid
    private Long rddocid;      // documento.docid (referencia)
    private String rdnrofactura;
    private Integer rdnrocuota;

    @JsonFormat(pattern = "yyyy-MM-dd")
    private LocalDate rdvencimiento;

    private double rdimporte;
}
