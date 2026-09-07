package com.MiSistemaReport.Implementacion;

import com.MiSistemaReport.Config.JasperReportLoader;
import com.MiSistemaReport.Connection.DataSourceManager;
import com.MiSistemaReport.ModelsDto.Report.EstadoCuentaProveedorFilaDto;
import com.MiSistemaReport.ModelsDto.Report.EstadoCuentaProveedorRequest;
import com.MiSistemaReport.Services.ProveedorReporteService;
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
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
@Slf4j
public class ProveedorReporteImpl implements ProveedorReporteService {

    private static final String REPORT_ESTADO_CUENTA = "Proveedor/proveedor_estado_cuenta";

    private final DataSourceManager dsManager;
    private final JasperReportLoader jasperLoader;

    @Override
    public ResponseEntity<byte[]> generarEstadoCuentaPdf(EstadoCuentaProveedorRequest request) {
        Long prvid = request != null ? request.getPrvid() : null;
        boolean unProveedor = prvid != null && prvid > 0;
        boolean soloPend = request != null && Boolean.TRUE.equals(request.getSoloPendientes());
        LocalDate desde = request != null ? request.getFechaDesde() : null;
        LocalDate hasta = request != null ? request.getFechaHasta() : null;

        try (Connection conn = dsManager.getDataSource()) {
            List<EstadoCuentaProveedorFilaDto> datos = new ArrayList<>();
            double totalMonto = 0, totalSaldo = 0;
            // Subtotales por proveedor (clave = ruc|nombre, igual que el corte del reporte).
            Map<String, Double> subMonto = new HashMap<>();
            Map<String, Double> subSaldo = new HashMap<>();
            Map<String, String> subMoneda = new HashMap<>();
            String sql = "SELECT p.prvrazon AS nombre, p.prvruc AS ruc, cc.ccunrocomp, cc.ccufeccompra, cc.ccumoneda, " +
                    "       COALESCE(t.tdodescri, cc.ccutipdoc) AS tipodoc, " +
                    "       cc.ccunumero, cc.ccucantcuotas, cc.ccufecvto, cc.ccumonto, cc.ccusaldo, cc.ccuestado " +
                    "FROM public.compra_cuota cc " +
                    "JOIN public.proveedor p ON p.prvid = cc.ccuprvid " +
                    "LEFT JOIN public.tipo_documento t ON t.tdocodigo = cc.ccutipdoc " +
                    "WHERE (?::bigint IS NULL OR cc.ccuprvid = ?::bigint) " +
                    "  AND (?::date IS NULL OR cc.ccufecvto >= ?::date) " +
                    "  AND (?::date IS NULL OR cc.ccufecvto <= ?::date) " +
                    "  AND (?::boolean IS NOT TRUE OR cc.ccuestado = 'PENDIENTE') " +
                    "ORDER BY p.prvrazon, cc.ccucompraid, cc.ccunumero";
            try (PreparedStatement st = conn.prepareStatement(sql)) {
                if (unProveedor) { st.setLong(1, prvid); st.setLong(2, prvid); }
                else { st.setNull(1, java.sql.Types.BIGINT); st.setNull(2, java.sql.Types.BIGINT); }
                if (desde != null) { st.setDate(3, Date.valueOf(desde)); st.setDate(4, Date.valueOf(desde)); }
                else { st.setNull(3, java.sql.Types.DATE); st.setNull(4, java.sql.Types.DATE); }
                if (hasta != null) { st.setDate(5, Date.valueOf(hasta)); st.setDate(6, Date.valueOf(hasta)); }
                else { st.setNull(5, java.sql.Types.DATE); st.setNull(6, java.sql.Types.DATE); }
                st.setBoolean(7, soloPend);

                try (ResultSet rs = st.executeQuery()) {
                    while (rs.next()) {
                        String moneda = rs.getString("ccumoneda");
                        double monto = rs.getDouble("ccumonto");
                        double saldo = rs.getDouble("ccusaldo");
                        totalMonto += monto;
                        totalSaldo += saldo;
                        String ruc = rs.getString("ruc");
                        String nom = rs.getString("nombre");
                        String key = (ruc == null ? "" : ruc) + "|" + (nom == null ? "" : nom);
                        subMonto.merge(key, monto, Double::sum);
                        subSaldo.merge(key, saldo, Double::sum);
                        subMoneda.put(key, moneda);
                        EstadoCuentaProveedorFilaDto f = new EstadoCuentaProveedorFilaDto();
                        f.setProveedorRuc(ruc);
                        f.setProveedorNombre(nom);
                        f.setTipodoc(rs.getString("tipodoc"));
                        f.setComprobante(rs.getString("ccunrocomp"));
                        f.setFechaCompra(fmtFecha(rs.getDate("ccufeccompra")));
                        f.setCuota(rs.getInt("ccunumero") + "/" + rs.getInt("ccucantcuotas"));
                        f.setVencimiento(fmtFecha(rs.getDate("ccufecvto")));
                        f.setMonto(fmtImporte(monto, moneda));
                        f.setSaldo(fmtImporte(saldo, moneda));
                        f.setEstado(rs.getString("ccuestado"));
                        datos.add(f);
                    }
                }
            }

            for (EstadoCuentaProveedorFilaDto f : datos) {
                String key = (f.getProveedorRuc() == null ? "" : f.getProveedorRuc()) + "|" +
                             (f.getProveedorNombre() == null ? "" : f.getProveedorNombre());
                String mon = subMoneda.getOrDefault(key, "PYG");
                f.setProveedorTotalMonto(fmtImporte(subMonto.getOrDefault(key, 0.0), mon));
                f.setProveedorTotalSaldo(fmtImporte(subSaldo.getOrDefault(key, 0.0), mon));
            }

            String monedaTot = "PYG";
            JasperReport report = jasperLoader.load(REPORT_ESTADO_CUENTA);
            Map<String, Object> params = new HashMap<>();
            params.put("filtroInfo", (unProveedor ? "Proveedor seleccionado" : "Todos los proveedores") +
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
            headers.setContentDisposition(ContentDisposition.inline().filename("estado_cuenta_proveedores.pdf").build());
            headers.setContentLength(pdf.length);
            return ResponseEntity.ok().headers(headers).body(pdf);
        } catch (Exception e) {
            log.error("Error generando estado de cuenta de proveedores", e);
            throw new RuntimeException("Error generando estado de cuenta de proveedores: " + e.getMessage(), e);
        }
    }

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
}
