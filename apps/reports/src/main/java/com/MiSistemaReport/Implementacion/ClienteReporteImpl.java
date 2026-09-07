package com.MiSistemaReport.Implementacion;

import com.MiSistemaReport.Config.JasperReportLoader;
import com.MiSistemaReport.Connection.DataSourceManager;
import com.MiSistemaReport.ModelsDto.Report.ClienteReporteDto;
import com.MiSistemaReport.ModelsDto.Report.ClienteReporteRequest;
import com.MiSistemaReport.ModelsDto.Report.EstadoCuentaFilaDto;
import com.MiSistemaReport.ModelsDto.Report.EstadoCuentaRequest;
import com.MiSistemaReport.Services.ClienteReporteService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import net.sf.jasperreports.engine.JasperExportManager;
import net.sf.jasperreports.engine.JasperFillManager;
import net.sf.jasperreports.engine.JasperPrint;
import net.sf.jasperreports.engine.JasperReport;
import net.sf.jasperreports.engine.data.JRBeanCollectionDataSource;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;

import java.sql.Connection;
import java.sql.Date;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
@Slf4j
public class ClienteReporteImpl implements ClienteReporteService {

    private static final String REPORT_NAME = "Cliente/cliente_reporte";
    private static final String REPORT_ESTADO_CUENTA = "Cliente/cliente_estado_cuenta";

    private final DataSourceManager dsManager;
    private final JasperReportLoader jasperLoader;

    @Override
    public ResponseEntity<byte[]> generarPdf(ClienteReporteRequest request) {
        LocalDate fechaDesde = request != null ? request.getFechaDesde() : null;
        LocalDate fechaHasta = request != null ? request.getFechaHasta() : null;

        try {
            List<ClienteReporteDto> datos = queryClientes(fechaDesde, fechaHasta);

            JasperReport report = jasperLoader.load(REPORT_NAME);

            Map<String, Object> params = new HashMap<>();
            params.put("fechaDesde", fechaDesde);
            params.put("fechaHasta", fechaHasta);

            JRBeanCollectionDataSource ds = new JRBeanCollectionDataSource(datos);
            JasperPrint print = JasperFillManager.fillReport(report, params, ds);
            byte[] pdf = JasperExportManager.exportReportToPdf(print);

            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.APPLICATION_PDF);
            headers.setContentDisposition(ContentDisposition.inline().filename("reporte_clientes.pdf").build());
            headers.setContentLength(pdf.length);
            return ResponseEntity.ok().headers(headers).body(pdf);

        } catch (Exception e) {
            log.error("Error generando reporte de clientes", e);
            throw new RuntimeException("Error generando reporte de clientes: " + e.getMessage(), e);
        }
    }

    @Override
    public ResponseEntity<byte[]> generarEstadoCuentaPdf(EstadoCuentaRequest request) {
        Long cliid = request != null ? request.getCliid() : null;
        boolean unCliente = cliid != null && cliid > 0;
        boolean soloPend = request != null && Boolean.TRUE.equals(request.getSoloPendientes());
        LocalDate desde = request != null ? request.getFechaDesde() : null;
        LocalDate hasta = request != null ? request.getFechaHasta() : null;

        try (Connection conn = dsManager.getDataSource()) {
            List<EstadoCuentaFilaDto> datos = new ArrayList<>();
            double totalMonto = 0, totalSaldo = 0;
            // Subtotales por cliente (clave = ruc|nombre, igual que el corte del reporte).
            Map<String, Double> subMonto = new HashMap<>();
            Map<String, Double> subSaldo = new HashMap<>();
            Map<String, String> subMoneda = new HashMap<>();
            // cliid nulo/0 => todas las cuotas de todos los clientes. Se ordena y corta por cliente.
            String sql = "SELECT c.clinom, c.cliruc, d.docnrocompleto, d.docfecemi, d.docmoneda, " +
                    "       COALESCE(dc.dcutipdesc, t.tdodescri) AS tipodoc, " +
                    "       dc.dcunumero, dc.dcucantcuotas, dc.dcufecvto, dc.dcumonto, dc.dcusaldo, dc.dcuestado " +
                    "FROM public.documento_cuota dc " +
                    "JOIN public.documento d ON d.docid = dc.dcudocid " +
                    "JOIN public.cliente   c ON c.cliid = d.doccliid " +
                    "LEFT JOIN public.tipo_documento t ON t.tdocodigo = d.doctipdoc " +
                    "WHERE (?::bigint IS NULL OR d.doccliid = ?::bigint) " +
                    "  AND (?::date IS NULL OR dc.dcufecvto >= ?::date) " +
                    "  AND (?::date IS NULL OR dc.dcufecvto <= ?::date) " +
                    "  AND (?::boolean IS NOT TRUE OR dc.dcuestado = 'PENDIENTE') " +
                    "ORDER BY c.clinom, d.docnrocompleto, dc.dcunumero";
            try (PreparedStatement st = conn.prepareStatement(sql)) {
                if (unCliente) { st.setLong(1, cliid); st.setLong(2, cliid); }
                else { st.setNull(1, java.sql.Types.BIGINT); st.setNull(2, java.sql.Types.BIGINT); }
                if (desde != null) { st.setDate(3, Date.valueOf(desde)); st.setDate(4, Date.valueOf(desde)); }
                else { st.setNull(3, java.sql.Types.DATE); st.setNull(4, java.sql.Types.DATE); }
                if (hasta != null) { st.setDate(5, Date.valueOf(hasta)); st.setDate(6, Date.valueOf(hasta)); }
                else { st.setNull(5, java.sql.Types.DATE); st.setNull(6, java.sql.Types.DATE); }
                st.setBoolean(7, soloPend);

                try (ResultSet rs = st.executeQuery()) {
                    while (rs.next()) {
                        String moneda = rs.getString("docmoneda");
                        double monto = rs.getDouble("dcumonto");
                        double saldo = rs.getDouble("dcusaldo");
                        totalMonto += monto;
                        totalSaldo += saldo;
                        String ruc = rs.getString("cliruc");
                        String nom = rs.getString("clinom");
                        String key = (ruc == null ? "" : ruc) + "|" + (nom == null ? "" : nom);
                        subMonto.merge(key, monto, Double::sum);
                        subSaldo.merge(key, saldo, Double::sum);
                        subMoneda.put(key, moneda);
                        EstadoCuentaFilaDto f = new EstadoCuentaFilaDto();
                        f.setClienteRuc(ruc);
                        f.setClienteNombre(nom);
                        f.setTipodoc(rs.getString("tipodoc"));
                        f.setFactura(rs.getString("docnrocompleto"));
                        f.setFechaEmision(fmtFecha(rs.getTimestamp("docfecemi")));
                        f.setCuota(rs.getInt("dcunumero") + "/" + rs.getInt("dcucantcuotas"));
                        f.setVencimiento(fmtFecha(rs.getDate("dcufecvto")));
                        f.setMonto(fmtImporte(monto, moneda));
                        f.setSaldo(fmtImporte(saldo, moneda));
                        f.setEstado(rs.getString("dcuestado"));
                        datos.add(f);
                    }
                }
            }

            // Subtotal por cliente (mismo valor en cada fila del cliente → se muestra en el pie del corte).
            for (EstadoCuentaFilaDto f : datos) {
                String key = (f.getClienteRuc() == null ? "" : f.getClienteRuc()) + "|" +
                             (f.getClienteNombre() == null ? "" : f.getClienteNombre());
                String mon = subMoneda.getOrDefault(key, "PYG");
                f.setClienteTotalMonto(fmtImporte(subMonto.getOrDefault(key, 0.0), mon));
                f.setClienteTotalSaldo(fmtImporte(subSaldo.getOrDefault(key, 0.0), mon));
            }

            String monedaTot = "PYG";
            JasperReport report = jasperLoader.load(REPORT_ESTADO_CUENTA);
            Map<String, Object> params = new HashMap<>();
            params.put("filtroInfo", (unCliente ? "Cliente seleccionado" : "Todos los clientes") +
                    " | Vencimiento:" +
                    (desde == null ? " (sin desde)" : " desde " + desde) +
                    (hasta == null ? " (sin hasta)" : " hasta " + hasta) +
                    " | " + (soloPend ? "Solo pendientes" : "Todas las cuotas"));
            params.put("totalMonto", fmtImporte(totalMonto, monedaTot));
            params.put("totalSaldo", fmtImporte(totalSaldo, monedaTot));

            JRBeanCollectionDataSource ds = new JRBeanCollectionDataSource(datos);
            JasperPrint print = JasperFillManager.fillReport(report, params, ds);
            byte[] pdf = JasperExportManager.exportReportToPdf(print);

            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.APPLICATION_PDF);
            headers.setContentDisposition(ContentDisposition.inline().filename("estado_cuenta.pdf").build());
            headers.setContentLength(pdf.length);
            return ResponseEntity.ok().headers(headers).body(pdf);
        } catch (Exception e) {
            log.error("Error generando estado de cuenta", e);
            throw new RuntimeException("Error generando estado de cuenta: " + e.getMessage(), e);
        }
    }

    // Formatea un importe por moneda: PYG sin decimales; otras con 2 (miles '.', decimal ',').
    private String fmtImporte(double valor, String moneda) {
        java.text.DecimalFormatSymbols s = new java.text.DecimalFormatSymbols();
        s.setGroupingSeparator('.');
        s.setDecimalSeparator(',');
        boolean pyg = moneda == null || "PYG".equalsIgnoreCase(moneda);
        return new java.text.DecimalFormat(pyg ? "#,##0" : "#,##0.00", s).format(valor);
    }

    private String fmtFecha(java.util.Date fecha) {
        return fecha != null ? new java.text.SimpleDateFormat("dd/MM/yyyy").format(fecha) : "";
    }

    private List<ClienteReporteDto> queryClientes(LocalDate fechaDesde, LocalDate fechaHasta) throws SQLException {
        String sql = "SELECT cliid, cliruc, clinom, clitel, climail, clidir, clifec " +
                "FROM public.cliente " +
                "WHERE (?::date IS NULL OR clifec::date >= ?::date) " +
                "  AND (?::date IS NULL OR clifec::date <= ?::date) " +
                "ORDER BY clinom";

        List<ClienteReporteDto> lista = new ArrayList<>();
        try (Connection conn = dsManager.getDataSource();
             PreparedStatement stmt = conn.prepareStatement(sql)) {

            Date desde = fechaDesde != null ? Date.valueOf(fechaDesde) : null;
            Date hasta = fechaHasta != null ? Date.valueOf(fechaHasta) : null;

            if (desde != null) {
                stmt.setDate(1, desde);
                stmt.setDate(2, desde);
            } else {
                stmt.setNull(1, java.sql.Types.DATE);
                stmt.setNull(2, java.sql.Types.DATE);
            }
            if (hasta != null) {
                stmt.setDate(3, hasta);
                stmt.setDate(4, hasta);
            } else {
                stmt.setNull(3, java.sql.Types.DATE);
                stmt.setNull(4, java.sql.Types.DATE);
            }

            try (ResultSet rs = stmt.executeQuery()) {
                while (rs.next()) {
                    ClienteReporteDto dto = new ClienteReporteDto();
                    dto.setCliid(rs.getLong("cliid"));
                    dto.setCliruc(rs.getString("cliruc"));
                    dto.setClinom(rs.getString("clinom"));
                    dto.setClitel(rs.getString("clitel"));
                    dto.setClimail(rs.getString("climail"));
                    dto.setClidir(rs.getString("clidir"));
                    Timestamp fec = rs.getTimestamp("clifec");
                    dto.setClifec(fec != null ? fec.toLocalDateTime() : null);
                    lista.add(dto);
                }
            }
        }
        return lista;
    }
}
