package com.MiSistemaReport.Services;

import com.MiSistemaReport.ModelsDto.Report.EstadoCuentaProveedorRequest;
import org.springframework.http.ResponseEntity;

public interface ProveedorReporteService {
    ResponseEntity<byte[]> generarEstadoCuentaPdf(EstadoCuentaProveedorRequest request);
}
