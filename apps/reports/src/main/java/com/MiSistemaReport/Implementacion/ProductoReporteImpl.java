package com.MiSistemaReport.Implementacion;

import com.MiSistemaReport.Config.JasperReportLoader;
import com.MiSistemaReport.Connection.DataSourceManager;
import com.MiSistemaReport.ModelsDto.Report.Producto.MovimientoStockReporteDto;
import com.MiSistemaReport.ModelsDto.Report.Producto.ProductoCostoDto;
import com.MiSistemaReport.ModelsDto.Report.Producto.ProductoDetalleDto;
import com.MiSistemaReport.ModelsDto.Report.Producto.ProductoGeneralDto;
import com.MiSistemaReport.ModelsDto.Report.Producto.ProductoMargenDto;
import com.MiSistemaReport.ModelsDto.Report.Producto.ProductoPrecioDto;
import com.MiSistemaReport.ModelsDto.Report.Producto.ProductoReporteRequest;
import com.MiSistemaReport.ModelsDto.Report.Producto.ProductoStockDto;
import com.MiSistemaReport.Services.ProductoReporteService;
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
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
@Slf4j
public class ProductoReporteImpl implements ProductoReporteService {

    private final DataSourceManager dsManager;
    private final JasperReportLoader jasperLoader;

    // =========================================================
    // 1. General
    // =========================================================
    @Override
    public ResponseEntity<byte[]> generalPdf(ProductoReporteRequest req) {
        try {
            List<ProductoGeneralDto> datos = queryGeneral(req);
            Map<String, Object> params = commonParams(req);
            return buildPdf("Producto/producto_general", params, datos, "producto_general.pdf");
        } catch (Exception e) {
            log.error("Error generando reporte general de productos", e);
            throw new RuntimeException("Error generando reporte general: " + e.getMessage(), e);
        }
    }

    private List<ProductoGeneralDto> queryGeneral(ProductoReporteRequest req) throws SQLException {
        String texto = textoFilter(req);
        StringBuilder sql = new StringBuilder(
                "SELECT p.proid, p.gtin, p.prodesc, " +
                        "COALESCE(c.cat_nom, '-') AS categoria, " +
                        "COALESCE(m.mar_nom, '-') AS marca, " +
                        "p.activo " +
                        "FROM public.producto p " +
                        "LEFT JOIN public.categoria c ON c.cat_id = p.categoria " +
                        "LEFT JOIN public.marca m ON m.mar_id = p.marca " +
                        "WHERE (p.prodesc ILIKE ? OR COALESCE(p.gtin, '') ILIKE ?)");
        boolean filterActivo = req != null && req.getActivo() != null;
        if (filterActivo) sql.append(" AND p.activo = ?");
        sql.append(" ORDER BY p.prodesc");

        List<ProductoGeneralDto> lista = new ArrayList<>();
        try (Connection conn = dsManager.getDataSource();
             PreparedStatement stmt = conn.prepareStatement(sql.toString())) {
            int i = 1;
            stmt.setString(i++, "%" + texto + "%");
            stmt.setString(i++, "%" + texto + "%");
            if (filterActivo) stmt.setBoolean(i++, req.getActivo());
            try (ResultSet rs = stmt.executeQuery()) {
                while (rs.next()) {
                    lista.add(new ProductoGeneralDto(
                            rs.getLong("proid"),
                            rs.getString("gtin"),
                            rs.getString("prodesc"),
                            rs.getString("categoria"),
                            rs.getString("marca"),
                            rs.getBoolean("activo")
                    ));
                }
            }
        }
        return lista;
    }

    // =========================================================
    // 2. Detallado
    // =========================================================
    @Override
    public ResponseEntity<byte[]> detallePdf(ProductoReporteRequest req) {
        try {
            List<ProductoDetalleDto> datos = queryDetalle(req);
            Map<String, Object> params = commonParams(req);
            return buildPdf("Producto/producto_detalle", params, datos, "producto_detalle.pdf");
        } catch (Exception e) {
            log.error("Error generando reporte detallado de productos", e);
            throw new RuntimeException("Error generando reporte detallado: " + e.getMessage(), e);
        }
    }

    private List<ProductoDetalleDto> queryDetalle(ProductoReporteRequest req) throws SQLException {
        String texto = textoFilter(req);
        StringBuilder sql = new StringBuilder(
                "SELECT p.proid, p.gtin, p.prodesc, " +
                        "CASE p.tipo_producto WHEN 1 THEN 'Producto' WHEN 2 THEN 'Servicio' ELSE 'Otro' END AS tipo_producto, " +
                        "u.descripcion AS unidad, " +
                        "COALESCE(c.cat_nom, '-') AS categoria, " +
                        "COALESCE(f.fam_nom, '-') AS familia, " +
                        "COALESCE(m.mar_nom, '-') AS marca, " +
                        "COALESCE(ub.ubi_ubicacion, '-') AS ubicacion, " +
                        "p.tasa_iva, p.ctrlstock, p.activo, p.proobs " +
                        "FROM public.producto p " +
                        "JOIN public.unidad_medida u ON u.codigo = p.unidad " +
                        "LEFT JOIN public.categoria c ON c.cat_id = p.categoria " +
                        "LEFT JOIN public.familia f ON f.fam_id = c.fam_id " +
                        "LEFT JOIN public.marca m ON m.mar_id = p.marca " +
                        "LEFT JOIN public.ubicacion ub ON ub.ubi_id = p.ubicacion " +
                        "WHERE (p.prodesc ILIKE ? OR COALESCE(p.gtin, '') ILIKE ?)");
        boolean filterActivo = req != null && req.getActivo() != null;
        if (filterActivo) sql.append(" AND p.activo = ?");
        sql.append(" ORDER BY p.prodesc");

        List<ProductoDetalleDto> lista = new ArrayList<>();
        try (Connection conn = dsManager.getDataSource();
             PreparedStatement stmt = conn.prepareStatement(sql.toString())) {
            int i = 1;
            stmt.setString(i++, "%" + texto + "%");
            stmt.setString(i++, "%" + texto + "%");
            if (filterActivo) stmt.setBoolean(i++, req.getActivo());
            try (ResultSet rs = stmt.executeQuery()) {
                while (rs.next()) {
                    lista.add(new ProductoDetalleDto(
                            rs.getLong("proid"),
                            rs.getString("gtin"),
                            rs.getString("prodesc"),
                            rs.getString("tipo_producto"),
                            rs.getString("unidad"),
                            rs.getString("categoria"),
                            rs.getString("familia"),
                            rs.getString("marca"),
                            rs.getString("ubicacion"),
                            rs.getDouble("tasa_iva"),
                            rs.getBoolean("ctrlstock"),
                            rs.getBoolean("activo"),
                            rs.getString("proobs")
                    ));
                }
            }
        }
        return lista;
    }

    // =========================================================
    // 3. Precios
    // =========================================================
    @Override
    public ResponseEntity<byte[]> preciosPdf(ProductoReporteRequest req) {
        try {
            List<ProductoPrecioDto> datos = queryPrecios(req);
            Map<String, Object> params = commonParams(req);
            boolean corte = req != null && Boolean.TRUE.equals(req.getCorteProducto());
            String reporte = corte ? "Producto/producto_precios_corte" : "Producto/producto_precios";
            return buildPdf(reporte, params, datos, "producto_precios.pdf");
        } catch (Exception e) {
            log.error("Error generando reporte de precios de productos", e);
            throw new RuntimeException("Error generando reporte de precios: " + e.getMessage(), e);
        }
    }

    private List<ProductoPrecioDto> queryPrecios(ProductoReporteRequest req) throws SQLException {
        String texto = textoFilter(req);
        StringBuilder sql = new StringBuilder(
                "SELECT p.proid, p.gtin, p.prodesc, " +
                        "t.tipnom AS tipo_precio, pp.moneda, pp.precio " +
                        "FROM public.producto p " +
                        "INNER JOIN public.precio_producto pp ON pp.id_producto = p.proid " +
                        "INNER JOIN public.tipoprecio t ON t.tipid = pp.tipo " +
                        "WHERE COALESCE(pp.estado, TRUE) = TRUE " +
                        "AND (p.prodesc ILIKE ? OR COALESCE(p.gtin, '') ILIKE ?)");
        boolean filterActivo = req != null && req.getActivo() != null;
        if (filterActivo) sql.append(" AND p.activo = ?");
        sql.append(" ORDER BY p.prodesc, t.tipnom");

        List<ProductoPrecioDto> lista = new ArrayList<>();
        try (Connection conn = dsManager.getDataSource();
             PreparedStatement stmt = conn.prepareStatement(sql.toString())) {
            int i = 1;
            stmt.setString(i++, "%" + texto + "%");
            stmt.setString(i++, "%" + texto + "%");
            if (filterActivo) stmt.setBoolean(i++, req.getActivo());
            try (ResultSet rs = stmt.executeQuery()) {
                while (rs.next()) {
                    lista.add(new ProductoPrecioDto(
                            rs.getLong("proid"),
                            rs.getString("gtin"),
                            rs.getString("prodesc"),
                            rs.getString("tipo_precio"),
                            rs.getString("moneda"),
                            rs.getDouble("precio")
                    ));
                }
            }
        }
        return lista;
    }

    // =========================================================
    // 4. Stock
    // =========================================================
    @Override
    public ResponseEntity<byte[]> stockPdf(ProductoReporteRequest req) {
        try {
            List<ProductoStockDto> datos = queryStock(req);
            Map<String, Object> params = commonParams(req);
            return buildPdf("Producto/producto_stock", params, datos, "producto_stock.pdf");
        } catch (Exception e) {
            log.error("Error generando reporte de stock de productos", e);
            throw new RuntimeException("Error generando reporte de stock: " + e.getMessage(), e);
        }
    }

    private List<ProductoStockDto> queryStock(ProductoReporteRequest req) throws SQLException {
        String texto = textoFilter(req);
        StringBuilder sql = new StringBuilder(
                "SELECT p.proid, p.gtin, p.prodesc, " +
                        "COALESCE(d.depnom, 'Sin deposito') AS deposito, " +
                        "COALESCE(s.cantidad, 0) AS cantidad, " +
                        "u.abreviatura AS unidad, " +
                        "CASE WHEN u.descripcion = 'Servicio' THEN 'N/A' " +
                        "ELSE concat(trim(trailing '.' from trim(trailing '0' from COALESCE(s.cantidad, 0)::text)), " +
                        "' ', u.abreviatura) END AS stock_formateado " +
                        "FROM public.producto p " +
                        "JOIN public.unidad_medida u ON u.codigo = p.unidad " +
                        "LEFT JOIN public.stock s ON s.id_producto = p.proid " +
                        "LEFT JOIN public.deposito d ON d.depid = s.id_deposito " +
                        "WHERE (p.prodesc ILIKE ? OR COALESCE(p.gtin, '') ILIKE ?)");
        boolean filterActivo = req != null && req.getActivo() != null;
        boolean filterDeposito = req != null && req.getIdDeposito() != null;
        boolean soloConStock = req != null && Boolean.TRUE.equals(req.getSoloConStock());
        if (filterActivo) sql.append(" AND p.activo = ?");
        if (filterDeposito) sql.append(" AND s.id_deposito = ?");
        if (soloConStock) sql.append(" AND COALESCE(s.cantidad, 0) > 0");
        sql.append(" ORDER BY p.prodesc, d.depnom");

        List<ProductoStockDto> lista = new ArrayList<>();
        try (Connection conn = dsManager.getDataSource();
             PreparedStatement stmt = conn.prepareStatement(sql.toString())) {
            int i = 1;
            stmt.setString(i++, "%" + texto + "%");
            stmt.setString(i++, "%" + texto + "%");
            if (filterActivo) stmt.setBoolean(i++, req.getActivo());
            if (filterDeposito) stmt.setLong(i++, req.getIdDeposito());
            try (ResultSet rs = stmt.executeQuery()) {
                while (rs.next()) {
                    lista.add(new ProductoStockDto(
                            rs.getLong("proid"),
                            rs.getString("gtin"),
                            rs.getString("prodesc"),
                            rs.getString("deposito"),
                            rs.getDouble("cantidad"),
                            rs.getString("unidad"),
                            rs.getString("stock_formateado")
                    ));
                }
            }
        }
        return lista;
    }

    // =========================================================
    // 5. Costos
    // =========================================================
    @Override
    public ResponseEntity<byte[]> costosPdf(ProductoReporteRequest req) {
        try {
            List<ProductoCostoDto> datos = queryCostos(req);
            Map<String, Object> params = commonParams(req);
            params.put("totalValorizado", fmtImporte(totalValorizadoCostos(req), "PYG"));
            return buildPdf("Producto/producto_costos", params, datos, "inventario_valorizado.pdf");
        } catch (Exception e) {
            log.error("Error generando reporte de costos de productos", e);
            throw new RuntimeException("Error generando reporte de costos: " + e.getMessage(), e);
        }
    }

    private List<ProductoCostoDto> queryCostos(ProductoReporteRequest req) throws SQLException {
        String texto = textoFilter(req);
        StringBuilder sql = new StringBuilder(
                "SELECT p.proid, p.gtin, p.prodesc, u.abreviatura AS unidad, " +
                        "COALESCE(s.stk, 0) AS cantidad, " +
                        "p.costo_ultimo, p.costo_promedio, " +
                        "COALESCE(s.stk, 0) * p.costo_promedio AS valorizado " +
                        "FROM public.producto p " +
                        "JOIN public.unidad_medida u ON u.codigo = p.unidad " +
                        "LEFT JOIN (SELECT id_producto, SUM(cantidad) AS stk FROM public.stock GROUP BY id_producto) s " +
                        "  ON s.id_producto = p.proid " +
                        "WHERE (p.prodesc ILIKE ? OR COALESCE(p.gtin, '') ILIKE ?)");
        boolean filterActivo = req != null && req.getActivo() != null;
        boolean soloConStock = req != null && Boolean.TRUE.equals(req.getSoloConStock());
        if (filterActivo) sql.append(" AND p.activo = ?");
        if (soloConStock) sql.append(" AND COALESCE(s.stk, 0) > 0");
        sql.append(" ORDER BY p.prodesc");

        // Los costos se guardan en la moneda de la compra; en v1 se asume PYG (sin decimales).
        String moneda = "PYG";
        List<ProductoCostoDto> lista = new ArrayList<>();
        try (Connection conn = dsManager.getDataSource();
             PreparedStatement stmt = conn.prepareStatement(sql.toString())) {
            int i = 1;
            stmt.setString(i++, "%" + texto + "%");
            stmt.setString(i++, "%" + texto + "%");
            if (filterActivo) stmt.setBoolean(i++, req.getActivo());
            try (ResultSet rs = stmt.executeQuery()) {
                while (rs.next()) {
                    lista.add(new ProductoCostoDto(
                            rs.getLong("proid"),
                            rs.getString("gtin"),
                            rs.getString("prodesc"),
                            rs.getString("unidad"),
                            fmtCantidad(rs.getDouble("cantidad")),
                            fmtImporte(rs.getDouble("costo_ultimo"), moneda),
                            fmtImporte(rs.getDouble("costo_promedio"), moneda),
                            fmtImporte(rs.getDouble("valorizado"), moneda)
                    ));
                }
            }
        }
        return lista;
    }

    private double totalValorizadoCostos(ProductoReporteRequest req) throws SQLException {
        String texto = textoFilter(req);
        StringBuilder sql = new StringBuilder(
                "SELECT COALESCE(SUM(COALESCE(s.stk, 0) * p.costo_promedio), 0) AS total " +
                        "FROM public.producto p " +
                        "LEFT JOIN (SELECT id_producto, SUM(cantidad) AS stk FROM public.stock GROUP BY id_producto) s " +
                        "  ON s.id_producto = p.proid " +
                        "WHERE (p.prodesc ILIKE ? OR COALESCE(p.gtin, '') ILIKE ?)");
        boolean filterActivo = req != null && req.getActivo() != null;
        boolean soloConStock = req != null && Boolean.TRUE.equals(req.getSoloConStock());
        if (filterActivo) sql.append(" AND p.activo = ?");
        if (soloConStock) sql.append(" AND COALESCE(s.stk, 0) > 0");

        try (Connection conn = dsManager.getDataSource();
             PreparedStatement stmt = conn.prepareStatement(sql.toString())) {
            int i = 1;
            stmt.setString(i++, "%" + texto + "%");
            stmt.setString(i++, "%" + texto + "%");
            if (filterActivo) stmt.setBoolean(i++, req.getActivo());
            try (ResultSet rs = stmt.executeQuery()) {
                return rs.next() ? rs.getDouble("total") : 0;
            }
        }
    }

    // =========================================================
    // 6. Márgenes
    // =========================================================
    @Override
    public ResponseEntity<byte[]> margenesPdf(ProductoReporteRequest req) {
        try {
            List<ProductoMargenDto> datos = queryMargenes(req);
            Map<String, Object> params = commonParams(req);
            params.put("filtroTipoPrecio", req != null ? req.getTipoPrecio() : null);
            params.put("filtroMoneda", req != null && req.getMoneda() != null ? req.getMoneda() : "PYG");
            return buildPdf("Producto/producto_margenes", params, datos, "producto_margenes.pdf");
        } catch (Exception e) {
            log.error("Error generando reporte de márgenes de productos", e);
            throw new RuntimeException("Error generando reporte de márgenes: " + e.getMessage(), e);
        }
    }

    private List<ProductoMargenDto> queryMargenes(ProductoReporteRequest req) throws SQLException {
        String texto = textoFilter(req);
        String moneda = (req != null && req.getMoneda() != null && !req.getMoneda().isBlank()) ? req.getMoneda() : "PYG";
        boolean filterTipo = req != null && req.getTipoPrecio() != null;
        StringBuilder sql = new StringBuilder(
                "SELECT p.proid, p.gtin, p.prodesc, " +
                        "pp.precio AS precio_venta, " +
                        "p.costo_promedio AS costo, " +
                        "(pp.precio - p.costo_promedio) AS margen, " +
                        "CASE WHEN pp.precio > 0 THEN (pp.precio - p.costo_promedio) / pp.precio * 100 ELSE 0 END AS margen_pct " +
                        "FROM public.producto p " +
                        "JOIN public.precio_producto pp ON pp.id_producto = p.proid AND COALESCE(pp.estado, TRUE) = TRUE " +
                        "WHERE pp.moneda = ? " +
                        "AND (p.prodesc ILIKE ? OR COALESCE(p.gtin, '') ILIKE ?)");
        boolean filterActivo = req != null && req.getActivo() != null;
        if (filterTipo) sql.append(" AND pp.tipo = ?");
        if (filterActivo) sql.append(" AND p.activo = ?");
        sql.append(" ORDER BY p.prodesc");

        List<ProductoMargenDto> lista = new ArrayList<>();
        try (Connection conn = dsManager.getDataSource();
             PreparedStatement stmt = conn.prepareStatement(sql.toString())) {
            int i = 1;
            stmt.setString(i++, moneda);
            stmt.setString(i++, "%" + texto + "%");
            stmt.setString(i++, "%" + texto + "%");
            if (filterTipo) stmt.setInt(i++, req.getTipoPrecio());
            if (filterActivo) stmt.setBoolean(i++, req.getActivo());
            try (ResultSet rs = stmt.executeQuery()) {
                while (rs.next()) {
                    lista.add(new ProductoMargenDto(
                            rs.getLong("proid"),
                            rs.getString("gtin"),
                            rs.getString("prodesc"),
                            fmtImporte(rs.getDouble("precio_venta"), moneda),
                            fmtImporte(rs.getDouble("costo"), moneda),
                            fmtImporte(rs.getDouble("margen"), moneda),
                            fmtPct(rs.getDouble("margen_pct"))
                    ));
                }
            }
        }
        return lista;
    }

    // Formateo de importes: PYG sin decimales (ej. 7.500); otras monedas con 2 decimales.
    // Separador de miles '.' y decimal ',' (formato Paraguay), sin depender del locale del JVM.
    private String fmtImporte(double valor, String moneda) {
        boolean pyg = moneda == null || moneda.isBlank() || "PYG".equalsIgnoreCase(moneda);
        java.text.DecimalFormatSymbols sym = new java.text.DecimalFormatSymbols();
        sym.setGroupingSeparator('.');
        sym.setDecimalSeparator(',');
        java.text.DecimalFormat df = new java.text.DecimalFormat(pyg ? "#,##0" : "#,##0.00", sym);
        return df.format(valor);
    }

    private String fmtCantidad(double valor) {
        java.text.DecimalFormatSymbols sym = new java.text.DecimalFormatSymbols();
        sym.setGroupingSeparator('.');
        sym.setDecimalSeparator(',');
        return new java.text.DecimalFormat("#,##0.###", sym).format(valor);
    }

    private String fmtPct(double valor) {
        java.text.DecimalFormatSymbols sym = new java.text.DecimalFormatSymbols();
        sym.setGroupingSeparator('.');
        sym.setDecimalSeparator(',');
        return new java.text.DecimalFormat("#,##0.0", sym).format(valor) + "%";
    }

    // =========================================================
    // 7. Movimientos de stock
    // =========================================================
    @Override
    public ResponseEntity<byte[]> movimientosPdf(ProductoReporteRequest req) {
        try {
            List<MovimientoStockReporteDto> datos = queryMovimientos(req);
            Map<String, Object> params = commonParams(req);
            params.put("filtroDesde", fmtFechaFiltro(req != null ? req.getFechaDesde() : null));
            params.put("filtroHasta", fmtFechaFiltro(req != null ? req.getFechaHasta() : null));
            params.put("filtroTipo", (req != null && req.getTipoMovimiento() != null && !req.getTipoMovimiento().isBlank())
                    ? tipoLabel(req.getTipoMovimiento()) : "Todos");
            params.put("filtroOrigen", origenLabel(req != null ? req.getOrigen() : null));
            return buildPdf("Producto/producto_movimientos", params, datos, "producto_movimientos.pdf");
        } catch (Exception e) {
            log.error("Error generando reporte de movimientos de stock", e);
            throw new RuntimeException("Error generando reporte de movimientos: " + e.getMessage(), e);
        }
    }

    private List<MovimientoStockReporteDto> queryMovimientos(ProductoReporteRequest req) throws SQLException {
        String texto = textoFilter(req);
        StringBuilder sql = new StringBuilder(
                "SELECT ms.fecha_movimiento AS fecha, p.prodesc AS producto, " +
                        "COALESCE(d.depnom, '-') AS deposito, " +
                        "CASE ms.origen_movimiento WHEN 'FC' THEN 'Compra' WHEN 'FV' THEN 'Venta' " +
                        "  WHEN 'AJS' THEN 'Ajuste' ELSE ms.origen_movimiento END AS origen, " +
                        "ms.tipo_movimiento AS tipo, ms.cantidad, ms.costo_unitario, ms.costo_total, " +
                        "COALESCE(ms.documento_referencia, '') AS documento " +
                        "FROM public.movimiento_stock ms " +
                        "JOIN public.producto p ON p.proid = ms.id_producto " +
                        "LEFT JOIN public.deposito d ON d.depid = ms.id_deposito " +
                        "WHERE (p.prodesc ILIKE ? OR COALESCE(p.gtin, '') ILIKE ?)");
        boolean filterDeposito = req != null && req.getIdDeposito() != null;
        boolean filterDesde = req != null && req.getFechaDesde() != null && !req.getFechaDesde().isBlank();
        boolean filterHasta = req != null && req.getFechaHasta() != null && !req.getFechaHasta().isBlank();
        boolean filterTipo = req != null && req.getTipoMovimiento() != null && !req.getTipoMovimiento().isBlank();
        boolean filterOrigen = req != null && req.getOrigen() != null && !req.getOrigen().isBlank();
        if (filterDeposito) sql.append(" AND ms.id_deposito = ?");
        if (filterDesde) sql.append(" AND ms.fecha_movimiento::date >= ?::date");
        if (filterHasta) sql.append(" AND ms.fecha_movimiento::date <= ?::date");
        if (filterTipo) sql.append(" AND ms.tipo_movimiento = ?::tipo_movimiento_enum");
        if (filterOrigen) sql.append(" AND ms.origen_movimiento = ?");
        sql.append(" ORDER BY p.prodesc ASC, ms.fecha_movimiento DESC, ms.id_movimiento DESC");

        java.time.format.DateTimeFormatter fmtFecha = java.time.format.DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm:ss");
        List<MovimientoStockReporteDto> lista = new ArrayList<>();
        try (Connection conn = dsManager.getDataSource();
             PreparedStatement stmt = conn.prepareStatement(sql.toString())) {
            int i = 1;
            stmt.setString(i++, "%" + texto + "%");
            stmt.setString(i++, "%" + texto + "%");
            if (filterDeposito) stmt.setLong(i++, req.getIdDeposito());
            if (filterDesde) stmt.setString(i++, req.getFechaDesde());
            if (filterHasta) stmt.setString(i++, req.getFechaHasta());
            if (filterTipo) stmt.setString(i++, req.getTipoMovimiento());
            if (filterOrigen) stmt.setString(i++, req.getOrigen());
            try (ResultSet rs = stmt.executeQuery()) {
                while (rs.next()) {
                    java.sql.Timestamp f = rs.getTimestamp("fecha");
                    double cu = rs.getDouble("costo_unitario");
                    boolean cuNull = rs.wasNull();
                    double ct = rs.getDouble("costo_total");
                    boolean ctNull = rs.wasNull();
                    lista.add(new MovimientoStockReporteDto(
                            f != null ? f.toLocalDateTime().format(fmtFecha) : "",
                            rs.getString("producto"),
                            rs.getString("deposito"),
                            rs.getString("origen"),
                            tipoLabel(rs.getString("tipo")),
                            fmtCantidad(rs.getDouble("cantidad")),
                            cuNull ? "" : fmtImporte(cu, "PYG"),
                            ctNull ? "" : fmtImporte(ct, "PYG"),
                            rs.getString("documento")
                    ));
                }
            }
        }
        return lista;
    }

    private String tipoLabel(String tipo) {
        if ("ENTRADA".equals(tipo)) return "Entrada";
        if ("SALIDA".equals(tipo)) return "Salida";
        return tipo != null ? tipo : "";
    }

    private String origenLabel(String origen) {
        if (origen == null || origen.isBlank()) return "Todos";
        switch (origen) {
            case "FC": return "Compra";
            case "FV": return "Venta";
            case "AJS": return "Ajuste";
            default: return origen;
        }
    }

    // Fecha de filtro 'yyyy-MM-dd' -> 'dd/MM/yyyy'; vacío -> "-".
    private String fmtFechaFiltro(String iso) {
        if (iso == null || iso.isBlank()) return "-";
        try {
            java.time.LocalDate d = java.time.LocalDate.parse(iso);
            return d.format(java.time.format.DateTimeFormatter.ofPattern("dd/MM/yyyy"));
        } catch (Exception e) {
            return iso;
        }
    }

    // =========================================================
    // Helpers
    // =========================================================
    private String textoFilter(ProductoReporteRequest req) {
        return (req != null && req.getTexto() != null) ? req.getTexto() : "";
    }

    private Map<String, Object> commonParams(ProductoReporteRequest req) {
        Map<String, Object> params = new HashMap<>();
        params.put("filtroTexto", req != null && req.getTexto() != null ? req.getTexto() : "");
        params.put("filtroActivo", req != null ? req.getActivo() : null);
        params.put("filtroDeposito", req != null ? req.getIdDeposito() : null);
        return params;
    }

    private ResponseEntity<byte[]> buildPdf(String reportName, Map<String, Object> params,
                                             List<?> datos, String fileName) throws Exception {
        JasperReport report = jasperLoader.load(reportName);
        JRBeanCollectionDataSource ds = new JRBeanCollectionDataSource(datos);
        JasperPrint print = JasperFillManager.fillReport(report, params, ds);
        byte[] pdf = JasperExportManager.exportReportToPdf(print);

        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_PDF);
        headers.setContentDisposition(ContentDisposition.inline().filename(fileName).build());
        headers.setContentLength(pdf.length);
        return ResponseEntity.ok().headers(headers).body(pdf);
    }
}
