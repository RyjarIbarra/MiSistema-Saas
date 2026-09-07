package com.MiSistemaReport.ModelsDto.Report;

import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDate;

/** Filtros del Estado de Cuenta de Proveedores: proveedor (opcional), rango de vencimiento y pendientes. */
@AllArgsConstructor
@NoArgsConstructor
@Data
public class EstadoCuentaProveedorRequest {
    private Long prvid;
    private Boolean soloPendientes;

    @JsonFormat(pattern = "yyyy-MM-dd")
    private LocalDate fechaDesde;   // vencimiento desde

    @JsonFormat(pattern = "yyyy-MM-dd")
    private LocalDate fechaHasta;   // vencimiento hasta
}
