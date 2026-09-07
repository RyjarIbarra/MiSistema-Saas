package com.MiSistemaReport.Services;

import com.MiSistemaReport.ModelsDto.Report.ClienteReporteRequest;
import com.MiSistemaReport.ModelsDto.Report.EstadoCuentaRequest;
import org.springframework.http.ResponseEntity;

public interface ClienteReporteService {
    ResponseEntity<byte[]> generarPdf(ClienteReporteRequest request);
    ResponseEntity<byte[]> generarEstadoCuentaPdf(EstadoCuentaRequest request);
}
