package com.MiSistemaReport.Implementacion;

import com.MiSistemaReport.Config.JasperReportLoader;
import com.MiSistemaReport.Connection.DataSourceManager;
import com.MiSistemaReport.ModelsDto.Report.Banco.LibroMovimientoFilaDto;
import com.MiSistemaReport.ModelsDto.Report.Banco.LibroMovimientoRequest;
import com.MiSistemaReport.Services.BancoReporteService;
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
public class BancoReporteImpl implements BancoReporteService {

    private static final String REPORT_LIBRO = "Banco/banco_libro_movimiento";

    private final DataSourceManager dsManager;
    private final JasperReportLoader jasperLoader;

    @Override
    public ResponseEntity<byte[]> generarLibroMovimientoPdf(LibroMovimientoRequest request) {
        Long cbaid = request != null ? request.getCbaid() : null;
        if (cbaid == null || cbaid <= 0) {
            throw new IllegalArgumentException("Debe seleccionar una cuenta bancaria para el Libro de Movimientos.");
        }
        LocalDate desde = request.getFechaDesde();
        LocalDate hasta = request.getFechaHasta();

        try (Connection conn = dsManager.getDataSource()) {
            // ---- Encabezado: datos de la empresa (RUC con DV + razón social) ----
            String empresaRazon = "", empresaRuc = "";
            try (PreparedStatement st = conn.prepareStatement(
                    "SELECT ruc, dv_ruc, razon_social FROM public.empresa_configuracion ORDER BY id LIMIT 1");
                 ResultSet rs = st.executeQuery()) {
                if (rs.next()) {
                    empresaRazon = rs.getString("razon_social");
                    String ruc = rs.getString("ruc");
                    String dv = rs.getString("dv_ruc");
                    empresaRuc = (ruc == null ? "" : ruc) + (dv != null && !dv.isBlank() ? "-" + dv : "");
                }
            }

            // ---- Cabecera: datos de la cuenta y saldo inicial ----
            String alias = "", banco = "", nrocuenta = "", moneda = "PYG";
            double saldoIni = 0;
            String cuentaSql = "SELECT c.cbaalias, b.bannombre, c.cbanumero, c.cbamoneda, c.cbasaldoini " +
                    "FROM public.cuenta_bancaria c JOIN public.banco b ON b.banid = c.cbabanid " +
                    "WHERE c.cbaid = ?";
            try (PreparedStatement st = conn.prepareStatement(cuentaSql)) {
                st.setLong(1, cbaid);
                try (ResultSet rs = st.executeQuery()) {
                    if (rs.next()) {
                        alias = rs.getString("cbaalias");
                        banco = rs.getString("bannombre");
                        nrocuenta = rs.getString("cbanumero");
                        moneda = rs.getString("cbamoneda");
                        saldoIni = rs.getDouble("cbasaldoini");
                    } else {
                        throw new IllegalArgumentException("La cuenta bancaria no existe.");
                    }
                }
            }

            // ---- Saldo anterior: saldo inicial + movimientos VIGENTES anteriores al 'desde' ----
            double saldoAnterior = saldoIni;
            if (desde != null) {
                String prevSql = "SELECT COALESCE(SUM(m.mbaimporte * t.tmosigno), 0) AS mov " +
                        "FROM public.movimiento_bancario m " +
                        "JOIN public.tipo_movimiento t ON t.tmocodigo = m.mbatipo " +
                        "WHERE m.mbacbaid = ? AND m.mbaestado = 'VIGENTE' AND m.mbafecha < ?";
                try (PreparedStatement st = conn.prepareStatement(prevSql)) {
                    st.setLong(1, cbaid);
                    st.setDate(2, Date.valueOf(desde));
                    try (ResultSet rs = st.executeQuery()) {
                        if (rs.next()) saldoAnterior += rs.getDouble("mov");
                    }
                }
            }

            // ---- Movimientos del rango (VIGENTES), en orden cronológico para el saldo acumulado ----
            List<LibroMovimientoFilaDto> datos = new ArrayList<>();
            double saldo = saldoAnterior, totalDebito = 0, totalCredito = 0;
            String sql = "SELECT m.mbafecha, m.mbaconcepto, m.mbarefext, m.mbacontrapar, " +
                    "       m.mbaimporte, t.tmodescri, t.tmosigno " +
                    "FROM public.movimiento_bancario m " +
                    "JOIN public.tipo_movimiento t ON t.tmocodigo = m.mbatipo " +
                    "WHERE m.mbacbaid = ? AND m.mbaestado = 'VIGENTE' " +
                    "  AND (?::date IS NULL OR m.mbafecha >= ?::date) " +
                    "  AND (?::date IS NULL OR m.mbafecha <= ?::date) " +
                    "ORDER BY m.mbafecha ASC, m.mbanumero ASC";
            try (PreparedStatement st = conn.prepareStatement(sql)) {
                st.setLong(1, cbaid);
                if (desde != null) { st.setDate(2, Date.valueOf(desde)); st.setDate(3, Date.valueOf(desde)); }
                else { st.setNull(2, java.sql.Types.DATE); st.setNull(3, java.sql.Types.DATE); }
                if (hasta != null) { st.setDate(4, Date.valueOf(hasta)); st.setDate(5, Date.valueOf(hasta)); }
                else { st.setNull(4, java.sql.Types.DATE); st.setNull(5, java.sql.Types.DATE); }

                try (ResultSet rs = st.executeQuery()) {
                    while (rs.next()) {
                        double importe = rs.getDouble("mbaimporte");
                        int signo = rs.getInt("tmosigno");
                        saldo += importe * signo;
                        boolean ingreso = signo >= 0;
                        if (ingreso) totalCredito += importe; else totalDebito += importe;

                        LibroMovimientoFilaDto f = new LibroMovimientoFilaDto();
                        f.setFecha(fmtFecha(rs.getDate("mbafecha")));
                        f.setReferencia(rs.getString("mbarefext"));
                        f.setTipo(rs.getString("tmodescri"));
                        f.setConcepto(concepto(rs.getString("mbaconcepto"), rs.getString("mbacontrapar")));
                        f.setDebito(ingreso ? "" : fmtImporte(importe, moneda));
                        f.setCredito(ingreso ? fmtImporte(importe, moneda) : "");
                        f.setSaldo(fmtImporte(saldo, moneda));
                        datos.add(f);
                    }
                }
            }

            JasperReport report = jasperLoader.load(REPORT_LIBRO);
            Map<String, Object> params = new HashMap<>();
            params.put("empresaRazon", empresaRazon == null ? "" : empresaRazon);
            params.put("empresaRuc", empresaRuc.isEmpty() ? "" : "RUC: " + empresaRuc);
            params.put("cuentaInfo", (alias == null ? "" : alias) +
                    (banco != null && !banco.isEmpty() ? "  ·  " + banco : "") +
                    (nrocuenta != null && !nrocuenta.isEmpty() ? "  ·  Nº " + nrocuenta : "") +
                    "  ·  " + moneda);
            params.put("rangoInfo", "Período:" +
                    (desde == null ? " (desde el inicio)" : " desde " + fmtFecha(Date.valueOf(desde))) +
                    (hasta == null ? " hasta la fecha" : " hasta " + fmtFecha(Date.valueOf(hasta))));
            params.put("saldoAnterior", fmtImporte(saldoAnterior, moneda));
            params.put("totalDebito", fmtImporte(totalDebito, moneda));
            params.put("totalCredito", fmtImporte(totalCredito, moneda));
            params.put("saldoFinal", fmtImporte(saldo, moneda));

            JRBeanCollectionDataSource ds = new JRBeanCollectionDataSource(datos);
            JasperPrint print = JasperFillManager.fillReport(report, params, ds);
            byte[] pdf = JasperExportManager.exportReportToPdf(print);

            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.APPLICATION_PDF);
            headers.setContentDisposition(ContentDisposition.inline().filename("libro_movimientos.pdf").build());
            headers.setContentLength(pdf.length);
            return ResponseEntity.ok().headers(headers).body(pdf);
        } catch (IllegalArgumentException e) {
            throw e;
        } catch (Exception e) {
            log.error("Error generando libro de movimientos bancarios", e);
            throw new RuntimeException("Error generando libro de movimientos bancarios: " + e.getMessage(), e);
        }
    }

    // Concepto + contraparte en una sola celda (la referencia externa va en su propia columna).
    private String concepto(String concepto, String contrapar) {
        StringBuilder sb = new StringBuilder(concepto == null ? "" : concepto);
        if (contrapar != null && !contrapar.isBlank()) {
            if (sb.length() > 0) sb.append(" — ");
            sb.append(contrapar.trim());
        }
        return sb.toString();
    }

    // PYG sin decimales; otras monedas con 2 (miles '.', decimal ',').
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
