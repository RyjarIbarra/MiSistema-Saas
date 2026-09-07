package com.MiSistema.ModelsDto.Documento;

import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDate;

/** Cuota pendiente de cobro de un cliente (para el módulo de Cobros). */
@AllArgsConstructor
@NoArgsConstructor
@Data
public class CuotaPendienteDto {
    private long dcuid;
    private long dcudocid;
    private String docestab;       // establecimiento de la factura (para filtrar por sucursal)
    private String tipodoc;        // descripción del tipo de documento (Factura, Nota de Crédito, ...)
    private String nrofactura;     // 001-001-0001258
    private int dcunumero;
    private int dcucantcuotas;

    @JsonFormat(pattern = "yyyy-MM-dd")
    private LocalDate dcufecvto;

    private double dcumonto;
    private double dcusaldo;
    private String dcumoneda;
}
