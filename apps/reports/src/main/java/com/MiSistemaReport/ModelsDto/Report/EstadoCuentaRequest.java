package com.MiSistemaReport.ModelsDto.Report;

import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDate;

/** Filtros del reporte de Estado de Cuenta: cliente (obligatorio), rango de vencimiento y pendientes. */
@AllArgsConstructor
@NoArgsConstructor
@Data
public class EstadoCuentaRequest {
    private Long cliid;
    private Boolean soloPendientes;

    @JsonFormat(pattern = "yyyy-MM-dd")
    private LocalDate fechaDesde;   // vencimiento desde

    @JsonFormat(pattern = "yyyy-MM-dd")
    private LocalDate fechaHasta;   // vencimiento hasta
}
