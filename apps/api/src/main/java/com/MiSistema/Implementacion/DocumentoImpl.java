package com.MiSistema.Implementacion;

import com.MiSistema.Connection.DataSourceManager;
import com.MiSistema.GlobalExceptionHandler.ResponseBuilder;
import com.MiSistema.Modelos.ChequeTercero;
import com.MiSistema.Modelos.Documento;
import com.MiSistema.Modelos.DocumentoCuota;
import com.MiSistema.Modelos.DocumentoDetalle;
import com.MiSistema.Modelos.DocumentoMedio;
import com.MiSistema.Modelos.Efectivo;
import com.MiSistema.Modelos.MovimientoBancario;
import com.MiSistema.Modelos.MovimientoStock;
import com.MiSistema.ModelsDto.DefaultResponse;
import com.MiSistema.ModelsDto.Documento.CuotaPendienteDto;
import com.MiSistema.ModelsDto.Documento.DocumentoListDto;
import com.MiSistema.ModelsDto.Filter.DefaultFilter;
import com.MiSistema.Services.Audit_LogService;
import com.MiSistema.Services.ChequeTerceroService;
import com.MiSistema.Services.ClienteService;
import com.MiSistema.Services.DocumentoService;
import com.MiSistema.Services.EfectivoService;
import com.MiSistema.Services.EmpresaConfiguracionService;
import com.MiSistema.Services.MovimientoBancarioService;
import com.MiSistema.Services.MovimientoStockService;
import com.MiSistema.Services.PedidoService;
import com.MiSistema.Services.ProductoService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.sql.*;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

@Service
@RequiredArgsConstructor
@Slf4j
public class DocumentoImpl implements DocumentoService {

    private static final String ESTADO_EMITIDO = "EMITIDO";
    private static final String ESTADO_ANULADO = "ANULADO";
    private static final String ORIGEN_VENTA = "FV";   // Facturación Venta (sembrado en 'origen')

    private final DataSourceManager dsManager;
    // El alta/resolución de clientes vive en su propio dominio (ClienteImpl).
    // Facturación no toca la tabla cliente directamente: la usa por inyección de dependencias.
    private final ClienteService clienteService;
    private final MovimientoStockService movimientoStockService;   // descuenta stock al vender
    private final ProductoService productoService;                 // CMP para el costo de venta
    // La configuración operativa (depósito por defecto en venta) vive en su propio dominio.
    private final EmpresaConfiguracionService empresaConfiguracionService;
    // Al facturar un pedido, se marca como FACTURADO en su propio dominio (misma transacción).
    private final PedidoService pedidoService;
    // Instrumentos del cobro de una venta a CONTADO (creados en la misma transacción de la emisión).
    private final MovimientoBancarioService movimientoBancarioService;
    private final ChequeTerceroService chequeTerceroService;
    private final EfectivoService efectivoService;
    // Historial del sistema: registra la emisión/anulación de la factura (misma transacción).
    private final Audit_LogService auditLogService;

    // ---------- LIST ----------

    @Override
    public ResponseEntity<DefaultResponse<DocumentoListDto>> list(DefaultFilter filtro) {
        List<DocumentoListDto> arrayList = new ArrayList<>();
        long totalRecords;
        String texto = filtro.getTexto() != null ? filtro.getTexto() : "";

        String sql = "SELECT d.docid, d.docfecemi, td.tdodescri, d.docnrocompleto, t.timnumero, " +
                "       d.docliruc AS ruc, " +
                "       d.doclirazon, d.doccondvta, d.docmoneda, d.doctotal, d.docestado " +
                "FROM public.documento d " +
                "INNER JOIN public.timbrado t ON t.timid = d.doctimbrado " +
                "INNER JOIN public.tipo_documento td ON td.tdocodigo = d.doctipdoc " +
                "WHERE (d.docnrocompleto ILIKE ? OR d.doclirazon ILIKE ? OR d.docliruc ILIKE ?) " +
                "ORDER BY d.docfecemi DESC, d.docid DESC " +
                "LIMIT ? OFFSET ?";

        String countSql = "SELECT count(*) AS totalRecords FROM public.documento d " +
                "WHERE (d.docnrocompleto ILIKE ? OR d.doclirazon ILIKE ? OR d.docliruc ILIKE ?)";

        try (Connection conn = dsManager.getDataSource();
             PreparedStatement stmt = conn.prepareStatement(sql);
             PreparedStatement stmtCount = conn.prepareStatement(countSql)
        ) {
            stmt.setString(1, "%" + texto + "%");
            stmt.setString(2, "%" + texto + "%");
            stmt.setString(3, "%" + texto + "%");
            stmt.setLong(4, filtro.getLimit());
            stmt.setLong(5, filtro.getOffset());

            stmtCount.setString(1, "%" + texto + "%");
            stmtCount.setString(2, "%" + texto + "%");
            stmtCount.setString(3, "%" + texto + "%");
            try (ResultSet rsC = stmtCount.executeQuery()) {
                rsC.next();
                totalRecords = rsC.getLong("totalRecords");
            }

            try (ResultSet rs = stmt.executeQuery()) {
                while (rs.next()) {
                    DocumentoListDto dto = new DocumentoListDto();
                    dto.setDocid(rs.getLong("docid"));
                    Timestamp fecEmi = rs.getTimestamp("docfecemi");
                    dto.setFecha(fecEmi != null ? fecEmi.toLocalDateTime() : null);
                    dto.setTipodoc(rs.getString("tdodescri"));
                    dto.setComprobante(rs.getString("docnrocompleto"));
                    dto.setTimbrado(rs.getString("timnumero"));
                    dto.setRuc(rs.getString("ruc"));
                    dto.setCliente(rs.getString("doclirazon"));
                    dto.setCondicion(rs.getString("doccondvta"));
                    dto.setMoneda(rs.getString("docmoneda"));
                    dto.setTotal(rs.getDouble("doctotal"));
                    dto.setEstado(rs.getString("docestado"));
                    arrayList.add(dto);
                }
            }
            return ResponseBuilder.ok(arrayList, totalRecords);
        } catch (SQLException e) {
            log.error("SQLException: ", e);
            throw new RuntimeException(e);
        }
    }

    // ---------- GET BY ID ----------

    @Override
    public ResponseEntity<DefaultResponse<Documento>> getById(long id) {
        try (Connection conn = dsManager.getDataSource();
             PreparedStatement stmt = conn.prepareStatement("SELECT * FROM public.documento WHERE docid = ?")
        ) {
            stmt.setLong(1, id);
            try (ResultSet rs = stmt.executeQuery()) {
                if (rs.next()) {
                    Documento doc = mapDocumento(rs);
                    doc.setDetalle(loadDetalle(conn, id));
                    doc.setCuotas(loadCuotas(conn, id));
                    return ResponseBuilder.ok(doc);
                }
            }
        } catch (SQLException e) {
            log.error("SQLException: ", e);
            throw new RuntimeException(e);
        }
        return ResponseBuilder.error("Documento no encontrado.");
    }

    // ---------- INSERT ----------

    @Override
    public ResponseEntity<DefaultResponse<Documento>> insert(Documento documento) {
        if (documento.getDetalle() == null || documento.getDetalle().isEmpty()) {
            return ResponseBuilder.error("El documento debe tener al menos una línea de detalle.", HttpStatus.BAD_REQUEST);
        }
        if (documento.getDoctipdoc() == null || documento.getDoctimbrado() <= 0) {
            return ResponseBuilder.error("doctipdoc y doctimbrado son obligatorios.", HttpStatus.BAD_REQUEST);
        }
        if (documento.getDocliruc() == null || documento.getDocliruc().isBlank()) {
            return ResponseBuilder.error("docliruc es obligatorio.", HttpStatus.BAD_REQUEST);
        }
        if (documento.getDoclirazon() == null || documento.getDoclirazon().isBlank()) {
            return ResponseBuilder.error("doclirazon es obligatorio.", HttpStatus.BAD_REQUEST);
        }

        Connection conn = null;
        try {
            conn = dsManager.getDataSource();
            conn.setAutoCommit(false);

            // 1. Reservar número correlativo llamando a la función del BD
            int docnumero;
            try (PreparedStatement stmt = conn.prepareStatement("SELECT public.fn_timbrado_siguiente_numero(?::integer)")) {
                stmt.setLong(1, documento.getDoctimbrado());
                try (ResultSet rs = stmt.executeQuery()) {
                    rs.next();
                    docnumero = rs.getInt(1);
                }
            }
            documento.setDocnumero(docnumero);

            // 2. Snapshot del timbrado: establecimiento, punto de expedición y modalidad
            try (PreparedStatement stmt = conn.prepareStatement(
                    "SELECT timestab, timpunexp, timmodalid FROM public.timbrado WHERE timid = ?")) {
                stmt.setLong(1, documento.getDoctimbrado());
                try (ResultSet rs = stmt.executeQuery()) {
                    if (!rs.next()) throw new IllegalArgumentException("Timbrado inexistente.");
                    documento.setDocestab(rs.getString("timestab"));
                    documento.setDocpunexp(rs.getString("timpunexp"));
                    documento.setDocmodalid(rs.getString("timmodalid"));
                }
            }

            // 2.5. Resolver id del cliente por RUC (crear si no existe).
            // Se delega en ClienteService (dueño de la tabla cliente); pasamos la misma
            // Connection para que participe de esta transacción.
            long cliid = clienteService.resolverClienteId(conn, documento.getDocliruc(), documento.getDoclirazon());
            documento.setDoccliid(cliid);

            // 3. Insertar cabecera
            long docid;
            try (PreparedStatement stmt = conn.prepareStatement(INSERT_DOCUMENTO_SQL,
                    PreparedStatement.RETURN_GENERATED_KEYS)
            ) {
                bindDocumento(stmt, documento);
                stmt.execute();
                try (ResultSet rs = stmt.getGeneratedKeys()) {
                    rs.next();
                    docid = rs.getLong("docid");
                }
            }
            documento.setDocid(docid);

            // 4. Insertar detalle en batch
            insertDetalle(conn, docid, documento.getDetalle());

            // 4b. Si la venta es a crédito, generar y guardar el plan de cuotas.
            generarCuotasCredito(conn, documento);

            // 4c. Si la venta es a contado, cobrar en el acto: crea los instrumentos (movimiento/cheque/efectivo).
            crearMediosContado(conn, documento);

            // 5. Movimiento de stock valorizado (costo de venta = CMP del momento).
            moverStockVenta(conn, documento);

            // 6. Si la factura nace de un pedido, marcarlo como FACTURADO (atómico con la emisión).
            if (documento.getDocpedid() != null && documento.getDocpedid() > 0) {
                pedidoService.marcarFacturado(conn, documento.getDocpedid(), docid);
            }

            // 7. Historial: registrar la emisión (docnrocompleto es GENERATED, se lee tras el insert).
            String nroEmi = leerNroComprobante(conn, docid);
            auditLogService.registrar(conn, "EMITIR", "FACTURA", docid, "Facturación",
                    "Factura " + nroEmi + " · " + (documento.getDoclirazon() != null ? documento.getDoclirazon() : "") +
                    " · " + documento.getDocmoneda() + " " + documento.getDoctotal());

            conn.commit();

            // 5. Recargar completo (incluye docnrocompleto GENERATED, doccreated, docupdated)
            return getById(docid);

        } catch (IllegalArgumentException e) {
            rollback(conn);
            return ResponseBuilder.error(e.getMessage(), HttpStatus.BAD_REQUEST);
        } catch (SQLException e) {
            rollback(conn);
            log.error("SQLException: ", e);
            // Los errores de constraint del BD (rango de timbrado, IVA coherente, etc.) llegan acá
            return ResponseBuilder.error("Error al emitir documento: " + e.getMessage(), HttpStatus.BAD_REQUEST);
        } finally {
            close(conn);
        }
    }

    // ---------- ANULAR ----------

    @Override
    public ResponseEntity<DefaultResponse<String>> anular(long id, String motivo) {
        if (motivo == null || motivo.isBlank()) {
            return ResponseBuilder.error("El motivo de anulación es obligatorio.", HttpStatus.BAD_REQUEST);
        }

        Connection conn = null;
        try {
            conn = dsManager.getDataSource();
            conn.setAutoCommit(false);

            try (PreparedStatement stmtSel = conn.prepareStatement(
                    "SELECT docestado FROM public.documento WHERE docid = ?")) {
                stmtSel.setLong(1, id);
                try (ResultSet rs = stmtSel.executeQuery()) {
                    if (!rs.next()) {
                        rollback(conn);
                        return ResponseBuilder.error("Documento no encontrado.", HttpStatus.NOT_FOUND);
                    }
                    if (ESTADO_ANULADO.equals(rs.getString("docestado"))) {
                        rollback(conn);
                        return ResponseBuilder.error("El documento ya está anulado.", HttpStatus.BAD_REQUEST);
                    }
                }
            }

            // Facturación electrónica: la anulación debe pasar por el proceso de cancelación/anulación
            // de SIFEN (aún no implementado), no por la anulación interna.
            if (empresaConfiguracionService.esFacturadorElectronico(conn)) {
                rollback(conn);
                return ResponseBuilder.error("La empresa emite facturas electrónicas: la anulación debe " +
                        "realizarse por el proceso de cancelación/anulación de SIFEN (todavía no disponible).",
                        HttpStatus.BAD_REQUEST);
            }

            // Crédito con cobros: si alguna cuota ya recibió un cobro (saldo < monto) no se puede anular
            // la factura; primero hay que eliminar los cobros desde el módulo de Cobros.
            if (tieneCobros(conn, id)) {
                rollback(conn);
                return ResponseBuilder.error("La factura ya tiene cobros registrados. Antes de anularla, " +
                        "eliminá los cobros asociados desde el módulo de Cobros.", HttpStatus.BAD_REQUEST);
            }

            // Revierte el stock que movió la venta (si movió), en la misma transacción.
            revertirStockVenta(conn, id);

            // Revierte el cobro de contado (instrumentos), si la venta lo tenía.
            revertirMediosContado(conn, id);

            try (PreparedStatement stmtUpd = conn.prepareStatement("UPDATE public.documento SET " +
                    "docestado = ?, docmotanul = ?, docfecanul = NOW() WHERE docid = ?")) {
                stmtUpd.setString(1, ESTADO_ANULADO);
                stmtUpd.setString(2, motivo);
                stmtUpd.setLong(3, id);
                stmtUpd.execute();
            }

            // Anula las cuotas pendientes del documento (así el módulo de Cobros no las lista).
            try (PreparedStatement stmtCuo = conn.prepareStatement("UPDATE public.documento_cuota SET " +
                    "dcuestado = 'ANULADA' WHERE dcudocid = ? AND dcuestado = 'PENDIENTE'")) {
                stmtCuo.setLong(1, id);
                stmtCuo.execute();
            }

            // Historial: registrar la anulación (dentro de la transacción).
            auditLogService.registrar(conn, "ANULAR", "FACTURA", id, "Facturación",
                    "Anulación " + leerNroComprobante(conn, id) + " · Motivo: " + motivo);

            conn.commit();
            return ResponseBuilder.ok("Documento anulado correctamente.");
        } catch (SQLException e) {
            rollback(conn);
            log.error("SQLException: ", e);
            return ResponseBuilder.error("No se pudo anular el documento: " + e.getMessage(), HttpStatus.BAD_REQUEST);
        } finally {
            close(conn);
        }
    }

    /** Nº de comprobante completo (GENERATED) del documento, para el historial. */
    private String leerNroComprobante(Connection conn, long docid) throws SQLException {
        try (PreparedStatement st = conn.prepareStatement(
                "SELECT docnrocompleto FROM public.documento WHERE docid = ?")) {
            st.setLong(1, docid);
            try (ResultSet rs = st.executeQuery()) { return rs.next() ? rs.getString("docnrocompleto") : String.valueOf(docid); }
        }
    }

    /** ¿La factura ya recibió algún cobro? (alguna cuota con saldo &lt; monto y no anulada). */
    private boolean tieneCobros(Connection conn, long docid) throws SQLException {
        try (PreparedStatement st = conn.prepareStatement(
                "SELECT 1 FROM public.documento_cuota " +
                "WHERE dcudocid = ? AND dcuestado <> 'ANULADA' AND dcusaldo < dcumonto LIMIT 1")) {
            st.setLong(1, docid);
            try (ResultSet rs = st.executeQuery()) { return rs.next(); }
        }
    }

    // ---------- Movimiento de stock de la venta (costo de venta) ----------

    /**
     * Genera el movimiento de stock valorizado al emitir una venta. El costo del
     * movimiento es el CMP actual del producto (costo de venta). v1: solo descuentan
     * las ventas de mercadería (Factura/Boleta/Ticket); Nota de crédito y débito se
     * difieren. Usa el depósito por defecto (el sistema hoy no captura depósito en la venta).
     */
    private void moverStockVenta(Connection conn, Documento doc) throws SQLException {
        String tipo = direccionStockVenta(conn, doc.getDoctipdoc());
        if (tipo == null) return;
        Long depid = depositoParaVenta(conn, doc);
        if (depid == null) return;

        String ref = "Venta " + doc.getDocestab() + "-" + doc.getDocpunexp()
                + "-" + String.format("%07d", doc.getDocnumero());

        for (DocumentoDetalle d : doc.getDetalle()) {
            if (d.getDodproid() == null) continue;                 // concepto libre, sin producto
            long proid = d.getDodproid();
            if (!controlaStock(conn, proid)) continue;             // servicios / no controlados

            MovimientoStock mov = new MovimientoStock();
            mov.setId_producto(proid);
            mov.setId_deposito(depid);
            mov.setTipo_movimiento(tipo);
            mov.setCantidad(d.getDodcantidad());
            mov.setId_referencia(String.valueOf(doc.getDocid()));
            mov.setDocumento_referencia(ref);
            mov.setCosto_unitario(productoService.costoPromedioActual(conn, proid));   // costo de venta = CMP
            movimientoStockService.insert(mov, ORIGEN_VENTA, conn);
        }
    }

    /** Revierte los movimientos FV del documento (para anulación): cada uno se invierte con su mismo costo. */
    private void revertirStockVenta(Connection conn, long docid) throws SQLException {
        List<MovimientoStock> originales = new ArrayList<>();
        try (PreparedStatement st = conn.prepareStatement(
                "SELECT id_producto, id_deposito, cantidad, tipo_movimiento, costo_unitario " +
                "FROM public.movimiento_stock WHERE id_referencia = ? AND origen_movimiento = ?")) {
            st.setString(1, String.valueOf(docid));
            st.setString(2, ORIGEN_VENTA);
            try (ResultSet rs = st.executeQuery()) {
                while (rs.next()) {
                    MovimientoStock m = new MovimientoStock();
                    m.setId_producto(rs.getLong("id_producto"));
                    m.setId_deposito(rs.getLong("id_deposito"));
                    m.setCantidad(rs.getDouble("cantidad"));
                    m.setTipo_movimiento(rs.getString("tipo_movimiento"));
                    m.setCosto_unitario(rs.getBigDecimal("costo_unitario"));
                    originales.add(m);
                }
            }
        }
        for (MovimientoStock m : originales) {
            MovimientoStock rev = new MovimientoStock();
            rev.setId_producto(m.getId_producto());
            rev.setId_deposito(m.getId_deposito());
            rev.setTipo_movimiento("SALIDA".equals(m.getTipo_movimiento()) ? "ENTRADA" : "SALIDA");
            rev.setCantidad(m.getCantidad());
            rev.setId_referencia(String.valueOf(docid));
            rev.setDocumento_referencia("Anulación venta docid " + docid);
            rev.setCosto_unitario(m.getCosto_unitario());
            movimientoStockService.insert(rev, ORIGEN_VENTA, conn);
        }
    }

    /** Dirección del movimiento de stock según el tipo de documento. v1: SALIDA para venta de mercadería, null para NCR/NDE. */
    private String direccionStockVenta(Connection conn, String tipdoc) throws SQLException {
        try (PreparedStatement st = conn.prepareStatement(
                "SELECT tdositipo, tdosigno FROM public.tipo_documento WHERE tdocodigo = ?")) {
            st.setString(1, tipdoc);
            try (ResultSet rs = st.executeQuery()) {
                if (!rs.next()) return null;
                int sitipo = rs.getInt("tdositipo");
                boolean sitipoNull = rs.wasNull();
                int signo = rs.getInt("tdosigno");
                if (!sitipoNull && (sitipo == 5 || sitipo == 6)) return null;   // NCR / NDE: diferido
                return signo == 1 ? "SALIDA" : null;
            }
        }
    }

    /**
     * Depósito a usar para el movimiento de stock de la venta, en este orden:
     * 1) el que la empresa fuerza por configuración (usar_deposito_default_venta + deposito_default_id);
     * 2) el elegido en pantalla (docdepid), cuando la empresa no lo fuerza;
     * 3) como último recurso, el primer depósito de la tabla (compatibilidad).
     */
    private Long depositoParaVenta(Connection conn, Documento doc) throws SQLException {
        Long forzado = empresaConfiguracionService.depositoVentaDefault(conn);
        if (forzado != null) return forzado;
        if (doc.getDocdepid() != null && doc.getDocdepid() > 0) return doc.getDocdepid();
        return depositoDefault(conn);
    }

    private Long depositoDefault(Connection conn) throws SQLException {
        try (PreparedStatement st = conn.prepareStatement("SELECT depid FROM public.deposito ORDER BY depid LIMIT 1");
             ResultSet rs = st.executeQuery()) {
            return rs.next() ? rs.getLong("depid") : null;
        }
    }

    private boolean controlaStock(Connection conn, long proid) throws SQLException {
        try (PreparedStatement st = conn.prepareStatement("SELECT ctrlstock FROM public.producto WHERE proid = ?")) {
            st.setLong(1, proid);
            try (ResultSet rs = st.executeQuery()) { return rs.next() && rs.getBoolean("ctrlstock"); }
        }
    }

    // ---------- Detalle (hijos) ----------

    private void insertDetalle(Connection conn, long docid, List<DocumentoDetalle> detalle) throws SQLException {
        try (PreparedStatement stmt = conn.prepareStatement(INSERT_DETALLE_SQL)) {
            for (DocumentoDetalle d : detalle) {
                d.setDoddocid(docid);
                bindDetalle(stmt, d);
                stmt.addBatch();
            }
            stmt.executeBatch();
        }
    }

    private List<DocumentoDetalle> loadDetalle(Connection conn, long docid) throws SQLException {
        List<DocumentoDetalle> lista = new ArrayList<>();
        try (PreparedStatement stmt = conn.prepareStatement(
                "SELECT * FROM public.documento_detalle WHERE doddocid = ? ORDER BY dodorden")
        ) {
            stmt.setLong(1, docid);
            try (ResultSet rs = stmt.executeQuery()) {
                while (rs.next()) {
                    lista.add(mapDetalle(rs));
                }
            }
        }
        return lista;
    }

    // ---------- Cuotas de crédito ----------

    /**
     * Genera y guarda el plan de cuotas cuando la venta es a crédito (doccondvta = 'R') y hay al
     * menos una cuota. El saldo financiado (total - entrega) se reparte en N cuotas mensuales; la
     * última absorbe el remanente del redondeo (entera para PYG, 2 decimales para otras monedas).
     */
    private void generarCuotasCredito(Connection conn, Documento doc) throws SQLException {
        boolean credito = "R".equalsIgnoreCase(doc.getDoccondvta());
        int n = doc.getDoccuotas();
        if (!credito || n <= 0) return;

        boolean pyg = "PYG".equalsIgnoreCase(doc.getDocmoneda());
        double saldo = doc.getDoctotal() - doc.getDocentrega();
        if (saldo < 0) saldo = 0;

        LocalDate base = (doc.getDocfecemi() != null ? doc.getDocfecemi().toLocalDate() : LocalDate.now());
        double cuotaBase = pyg ? Math.round(saldo / n) : Math.round((saldo / n) * 100.0) / 100.0;

        // Datos de la factura, denormalizados en cada cuota (para recibos/reportes).
        java.sql.Date fecFactura = Date.valueOf(base);
        String nroFactura = String.format("%s-%s-%07d", doc.getDocestab(), doc.getDocpunexp(), doc.getDocnumero());
        String moneda = doc.getDocmoneda();
        String estab = doc.getDocestab();
        long cliid = doc.getDoccliid();
        String tipdoc = doc.getDoctipdoc();
        String tipdesc = tipoDocDescripcion(conn, tipdoc);

        // La entrega inicial se registra como "cuota 0" (vence en la fecha de emisión) para poder
        // emitir el recibo de esa entrega; el resto se financia en las cuotas 1..N.
        double entrega = doc.getDocentrega();
        if (pyg) entrega = Math.round(entrega);

        try (PreparedStatement stmt = conn.prepareStatement("INSERT INTO public.documento_cuota(" +
                "dcudocid, dcunumero, dcucantcuotas, dcufecvto, dcumonto, dcusaldo, " +
                "dcunrofactura, dcufecfactura, dcumoneda, dcuestab, dcucliid, dcutipdoc, dcutipdesc) " +
                "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)")) {
            if (entrega > 0) {
                bindCuota(stmt, doc.getDocid(), 0, n, Date.valueOf(base), entrega, nroFactura, fecFactura, moneda, estab, cliid, tipdoc, tipdesc);
                stmt.addBatch();
            }
            double acumulado = 0;
            for (int i = 1; i <= n; i++) {
                double monto = (i < n) ? cuotaBase : Math.round((saldo - acumulado) * 100.0) / 100.0;
                if (pyg) monto = Math.round(monto);
                acumulado += monto;
                bindCuota(stmt, doc.getDocid(), i, n, Date.valueOf(base.plusMonths(i)), monto, nroFactura, fecFactura, moneda, estab, cliid, tipdoc, tipdesc);
                stmt.addBatch();
            }
            stmt.executeBatch();
        }
    }

    // ---------- Cobro de contado (medios: efectivo / transferencia / cheque de tercero) ----------

    /**
     * Cobra en el acto una venta de mercadería a CONTADO creando los instrumentos de cada medio
     * (efectivo ingreso / movimiento bancario TRR / cheque de tercero en cartera) y la fila de
     * documento_medio, en la misma transacción de la emisión. Los medios son obligatorios y deben
     * sumar el total. No aplica a crédito ni a NC/ND (no son ventas que reciban dinero acá).
     */
    private void crearMediosContado(Connection conn, Documento doc) throws SQLException {
        boolean esVentaContado = "C".equalsIgnoreCase(doc.getDoccondvta())
                && direccionStockVenta(conn, doc.getDoctipdoc()) != null;
        if (!esVentaContado) return;

        List<DocumentoMedio> medios = doc.getMedios();
        double total = Math.round(doc.getDoctotal() * 100.0) / 100.0;
        if (medios == null || medios.isEmpty()) {
            throw new IllegalArgumentException("Una venta a contado requiere el detalle de cobro (formas de pago).");
        }
        double suma = 0;
        for (DocumentoMedio m : medios) {
            if (m.getDmimporte() <= 0) throw new IllegalArgumentException("El importe de cada forma de pago debe ser mayor a cero.");
            if ("TRANSFERENCIA".equals(m.getDmforma()) && (m.getCbaid() == null || m.getCbaid() <= 0))
                throw new IllegalArgumentException("Elegí la cuenta bancaria de la transferencia.");
            if ("CHEQUE".equals(m.getDmforma()) && (m.getChbanid() == null || m.getChnumero() == null || m.getChnumero().isBlank()
                    || m.getChlibrador() == null || m.getChlibrador().isBlank() || m.getChfecemi() == null))
                throw new IllegalArgumentException("Completá los datos del cheque (banco, número, librador y fecha).");
            suma += m.getDmimporte();
        }
        if (Math.abs(Math.round(suma * 100.0) / 100.0 - total) > 0.01) {
            throw new IllegalArgumentException("El total de las formas de pago no coincide con el total de la venta.");
        }

        String moneda = doc.getDocmoneda() != null ? doc.getDocmoneda() : "PYG";
        String nro = String.format("%s-%s-%07d", doc.getDocestab(), doc.getDocpunexp(), doc.getDocnumero());
        String concepto = "Venta contado " + nro + (doc.getDoclirazon() != null ? " - " + doc.getDoclirazon() : "");
        LocalDate fecha = doc.getDocfecemi() != null ? doc.getDocfecemi().toLocalDate() : LocalDate.now();

        try (PreparedStatement st = conn.prepareStatement("INSERT INTO public.documento_medio(" +
                "dmdocid, dmforma, dmimporte, dmmbaid, dmchtid, dmefid) VALUES (?, ?, ?, ?, ?, ?)")) {
            for (DocumentoMedio m : medios) {
                Long mbaid = null, chtid = null, efid = null;
                BigDecimal imp = BigDecimal.valueOf(m.getDmimporte());
                switch (m.getDmforma()) {
                    case "EFECTIVO": {
                        Efectivo e = new Efectivo();
                        e.setEforigen("VENTA");
                        e.setEfidref(doc.getDocid());
                        e.setEftipo("INGRESO");
                        e.setEffecha(fecha);
                        e.setEfmonto(m.getDmimporte());
                        e.setEfmoneda(moneda);
                        e.setEfconcepto(concepto);
                        e.setEfusucrea(doc.getDocusucrea());
                        efid = efectivoService.registrarInterno(conn, e);
                        break;
                    }
                    case "TRANSFERENCIA": {
                        MovimientoBancario mov = new MovimientoBancario();
                        mov.setMbacbaid(m.getCbaid());
                        mov.setMbatipo("TRR");
                        mov.setMbafecha(fecha);
                        mov.setMbaimporte(imp);
                        mov.setMbaconcepto(concepto);
                        mov.setMbarefext((m.getReferencia() != null && !m.getReferencia().isBlank()) ? m.getReferencia().trim() : nro);
                        mov.setMbacontrapar((m.getContraparte() != null && !m.getContraparte().isBlank()) ? m.getContraparte().trim() : doc.getDoclirazon());
                        mov.setMbacontraruc(doc.getDocliruc());
                        mov.setMbausucrea(doc.getDocusucrea());
                        mov.setMbaorigid("FV");   // origen de negocio: Facturación Venta
                        mbaid = movimientoBancarioService.registrarInterno(conn, mov, "COBRANZA");
                        break;
                    }
                    case "CHEQUE": {
                        ChequeTercero ch = new ChequeTercero();
                        ch.setChtbanid(m.getChbanid());
                        ch.setChtnumero(m.getChnumero());
                        ch.setChtcuenta(m.getChcuenta());
                        ch.setChtlibrador(m.getChlibrador());
                        ch.setChtlibruc(m.getChlibruc());
                        ch.setChtdiferido(m.isChdiferido());
                        ch.setChtfecemi(m.getChfecemi());
                        ch.setChtfecpago(m.getChfecpago());
                        ch.setChtfecrec(fecha);
                        ch.setChtimporte(imp);
                        ch.setChtmoneda(moneda);
                        ch.setChtcliid(doc.getDoccliid());
                        ch.setChtobserva(concepto);
                        ch.setChtusucrea(doc.getDocusucrea());
                        ch.setChtorigid("FV");   // origen de negocio: Facturación Venta
                        chtid = chequeTerceroService.recibirInterno(conn, ch);
                        break;
                    }
                    default:
                        throw new SQLException("Forma de pago inválida: " + m.getDmforma());
                }
                st.setLong(1, doc.getDocid());
                st.setString(2, m.getDmforma());
                st.setDouble(3, m.getDmimporte());
                st.setObject(4, mbaid);
                st.setObject(5, chtid);
                st.setObject(6, efid);
                st.addBatch();
            }
            st.executeBatch();
        }
    }

    /** Revierte los instrumentos del cobro de contado al anular la venta (borra documento_medio primero). */
    private void revertirMediosContado(Connection conn, long docid) throws SQLException {
        List<Long> mbaids = new ArrayList<>(), chtids = new ArrayList<>(), efids = new ArrayList<>();
        try (PreparedStatement st = conn.prepareStatement(
                "SELECT dmmbaid, dmchtid, dmefid FROM public.documento_medio WHERE dmdocid = ?")) {
            st.setLong(1, docid);
            try (ResultSet rs = st.executeQuery()) {
                while (rs.next()) {
                    Long mbaid = (Long) rs.getObject("dmmbaid");
                    Long chtid = (Long) rs.getObject("dmchtid");
                    Long efid = (Long) rs.getObject("dmefid");
                    if (mbaid != null) mbaids.add(mbaid);
                    if (chtid != null) chtids.add(chtid);
                    if (efid != null) efids.add(efid);
                }
            }
        }
        try (PreparedStatement del = conn.prepareStatement("DELETE FROM public.documento_medio WHERE dmdocid = ?")) {
            del.setLong(1, docid);
            del.executeUpdate();
        }
        for (Long mbaid : mbaids) movimientoBancarioService.anularInterno(conn, mbaid, "Anulación de venta contado", null);
        for (Long chtid : chtids) chequeTerceroService.revertirDeCobro(conn, chtid);
        for (Long efid : efids) efectivoService.anularInterno(conn, efid);
    }

    private String tipoDocDescripcion(Connection conn, String tipdoc) throws SQLException {
        if (tipdoc == null) return null;
        try (PreparedStatement st = conn.prepareStatement(
                "SELECT tdodescri FROM public.tipo_documento WHERE tdocodigo = ?")) {
            st.setString(1, tipdoc);
            try (ResultSet rs = st.executeQuery()) {
                return rs.next() ? rs.getString("tdodescri") : null;
            }
        }
    }

    private void bindCuota(PreparedStatement stmt, long docid, int numero, int cantCuotas, java.sql.Date fecvto,
                           double monto, String nroFactura, java.sql.Date fecFactura, String moneda, String estab,
                           long cliid, String tipdoc, String tipdesc) throws SQLException {
        stmt.setLong(1, docid);
        stmt.setInt(2, numero);
        stmt.setInt(3, cantCuotas);
        stmt.setDate(4, fecvto);
        stmt.setDouble(5, monto);
        stmt.setDouble(6, monto);        // saldo inicial = monto
        stmt.setString(7, nroFactura);
        stmt.setDate(8, fecFactura);
        stmt.setString(9, moneda);
        stmt.setString(10, estab);
        stmt.setLong(11, cliid);
        stmt.setString(12, tipdoc);
        stmt.setString(13, tipdesc);
    }

    private List<DocumentoCuota> loadCuotas(Connection conn, long docid) throws SQLException {
        List<DocumentoCuota> lista = new ArrayList<>();
        try (PreparedStatement stmt = conn.prepareStatement(
                "SELECT * FROM public.documento_cuota WHERE dcudocid = ? ORDER BY dcunumero")
        ) {
            stmt.setLong(1, docid);
            try (ResultSet rs = stmt.executeQuery()) {
                while (rs.next()) {
                    DocumentoCuota c = new DocumentoCuota();
                    c.setDcuid(rs.getLong("dcuid"));
                    c.setDcudocid(rs.getLong("dcudocid"));
                    c.setDcunumero(rs.getInt("dcunumero"));
                    c.setDcucantcuotas(rs.getInt("dcucantcuotas"));
                    Date f = rs.getDate("dcufecvto");
                    c.setDcufecvto(f != null ? f.toLocalDate() : null);
                    c.setDcumonto(rs.getDouble("dcumonto"));
                    c.setDcusaldo(rs.getDouble("dcusaldo"));
                    c.setDcuestado(rs.getString("dcuestado"));
                    c.setDcunrofactura(rs.getString("dcunrofactura"));
                    Date ff = rs.getDate("dcufecfactura");
                    c.setDcufecfactura(ff != null ? ff.toLocalDate() : null);
                    c.setDcumoneda(rs.getString("dcumoneda"));
                    c.setDcuestab(rs.getString("dcuestab"));
                    c.setDcucliid((Long) rs.getObject("dcucliid"));
                    c.setDcutipdoc(rs.getString("dcutipdoc"));
                    c.setDcutipdesc(rs.getString("dcutipdesc"));
                    lista.add(c);
                }
            }
        }
        return lista;
    }

    // ---------- Cobros de cuotas (para el módulo de Cobros) ----------

    @Override
    public ResponseEntity<DefaultResponse<CuotaPendienteDto>> cuotasPendientes(long cliid) {
        // Sin join: los datos de la factura viven denormalizados en la cuota (dcucliid/dcuestab/
        // dcunrofactura/dcumoneda). Las cuotas de un documento anulado quedan en estado ANULADA.
        String sql = "SELECT dc.dcuid, dc.dcudocid, dc.dcunumero, dc.dcucantcuotas, dc.dcufecvto, " +
                "       dc.dcumonto, dc.dcusaldo, dc.dcuestab AS docestab, dc.dcutipdesc AS tipodoc, " +
                "       dc.dcunrofactura AS nrofactura, dc.dcumoneda AS moneda " +
                "FROM public.documento_cuota dc " +
                "WHERE dc.dcucliid = ? AND dc.dcusaldo > 0 AND dc.dcuestado = 'PENDIENTE' " +
                "ORDER BY dc.dcufecvto, dc.dcudocid, dc.dcunumero";
        List<CuotaPendienteDto> lista = new ArrayList<>();
        try (Connection conn = dsManager.getDataSource();
             PreparedStatement st = conn.prepareStatement(sql)) {
            st.setLong(1, cliid);
            try (ResultSet rs = st.executeQuery()) {
                while (rs.next()) {
                    CuotaPendienteDto c = new CuotaPendienteDto();
                    c.setDcuid(rs.getLong("dcuid"));
                    c.setDcudocid(rs.getLong("dcudocid"));
                    c.setDcunumero(rs.getInt("dcunumero"));
                    c.setDcucantcuotas(rs.getInt("dcucantcuotas"));
                    Date f = rs.getDate("dcufecvto");
                    c.setDcufecvto(f != null ? f.toLocalDate() : null);
                    c.setDcumonto(rs.getDouble("dcumonto"));
                    c.setDcusaldo(rs.getDouble("dcusaldo"));
                    c.setDocestab(rs.getString("docestab"));
                    c.setTipodoc(rs.getString("tipodoc"));
                    c.setNrofactura(rs.getString("nrofactura"));
                    c.setDcumoneda(rs.getString("moneda"));
                    lista.add(c);
                }
            }
            return ResponseBuilder.ok(lista, lista.size());
        } catch (SQLException e) {
            log.error("SQLException cuotasPendientes: ", e);
            throw new RuntimeException(e);
        }
    }

    @Override
    public void aplicarCobro(Connection conn, long dcuid, double importe) throws SQLException {
        double saldo;
        try (PreparedStatement st = conn.prepareStatement(
                "SELECT dcusaldo FROM public.documento_cuota WHERE dcuid = ? FOR UPDATE")) {
            st.setLong(1, dcuid);
            try (ResultSet rs = st.executeQuery()) {
                if (!rs.next()) throw new SQLException("Cuota " + dcuid + " inexistente.");
                saldo = rs.getDouble("dcusaldo");
            }
        }
        double nuevoSaldo = Math.round((saldo - importe) * 100.0) / 100.0;
        if (nuevoSaldo < -0.009) throw new SQLException("El importe supera el saldo de la cuota " + dcuid + ".");
        if (nuevoSaldo < 0) nuevoSaldo = 0;
        String estado = nuevoSaldo <= 0.009 ? "PAGADA" : "PENDIENTE";
        try (PreparedStatement st = conn.prepareStatement(
                "UPDATE public.documento_cuota SET dcusaldo = ?, dcuestado = ? WHERE dcuid = ?")) {
            st.setDouble(1, nuevoSaldo);
            st.setString(2, estado);
            st.setLong(3, dcuid);
            st.executeUpdate();
        }
    }

    @Override
    public void revertirCobro(Connection conn, long dcuid, double importe) throws SQLException {
        try (PreparedStatement st = conn.prepareStatement(
                "UPDATE public.documento_cuota SET dcusaldo = dcusaldo + ?, dcuestado = 'PENDIENTE' WHERE dcuid = ?")) {
            st.setDouble(1, importe);
            st.setLong(2, dcuid);
            st.executeUpdate();
        }
    }

    // ---------- SQL constantes ----------

    private static final String INSERT_DOCUMENTO_SQL = "INSERT INTO public.documento(" +
            "doctipdoc, doctimbrado, docestab, docpunexp, docnumero, docmodalid, doccontingen, " +
            "docfecemi, docfecvto, doccliid, doccajaap, " +
            "doclirazon, docliruc, doclidirec, " +
            "doccondvta, doccuotas, docmoneda, doctipcambio, " +
            "docexentas, docexoneradas, docgravada5, docgravada10, dociva5, dociva10, doctotiva, doctotdesc, doctotal, " +
            "docestado, docobserva, docusucrea) " +
            "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)";

    private static final String INSERT_DETALLE_SQL = "INSERT INTO public.documento_detalle(" +
            "doddocid, dodorden, dodproid, dodcodigo, doddescri, dodunimed, " +
            "dodcantidad, dodpreuni, doddescuni, " +
            "dodafectiva, dodtasaiva, dodpropiva, " +
            "dodbaseimp, dodmontoiva, dodsubtotal, dodlote, dodfecvto) " +
            "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)";

    // ---------- Bindings ----------

    private void bindDocumento(PreparedStatement stmt, Documento d) throws SQLException {
        int i = 1;
        stmt.setString(i++, d.getDoctipdoc());
        stmt.setLong(i++, d.getDoctimbrado());
        stmt.setString(i++, d.getDocestab());
        stmt.setString(i++, d.getDocpunexp());
        stmt.setInt(i++, d.getDocnumero());
        stmt.setString(i++, d.getDocmodalid());
        stmt.setBoolean(i++, d.isDoccontingen());

        stmt.setTimestamp(i++, d.getDocfecemi() != null ? Timestamp.valueOf(d.getDocfecemi()) : Timestamp.valueOf(java.time.LocalDateTime.now()));
        stmt.setDate(i++, d.getDocfecvto() != null ? Date.valueOf(d.getDocfecvto()) : null);
        stmt.setLong(i++, d.getDoccliid());
        stmt.setObject(i++, d.getDoccajaap());

        stmt.setString(i++, d.getDoclirazon());
        stmt.setString(i++, d.getDocliruc());
        stmt.setString(i++, d.getDoclidirec());

        stmt.setString(i++, d.getDoccondvta());
        stmt.setInt(i++, d.getDoccuotas());
        stmt.setString(i++, d.getDocmoneda());
        stmt.setDouble(i++, d.getDoctipcambio() > 0 ? d.getDoctipcambio() : 1.0);

        stmt.setDouble(i++, d.getDocexentas());
        stmt.setDouble(i++, d.getDocexoneradas());
        stmt.setDouble(i++, d.getDocgravada5());
        stmt.setDouble(i++, d.getDocgravada10());
        stmt.setDouble(i++, d.getDociva5());
        stmt.setDouble(i++, d.getDociva10());
        stmt.setDouble(i++, d.getDoctotiva());
        stmt.setDouble(i++, d.getDoctotdesc());
        stmt.setDouble(i++, d.getDoctotal());

        stmt.setString(i++, d.getDocestado() != null ? d.getDocestado() : ESTADO_EMITIDO);
        stmt.setString(i++, d.getDocobserva());
        stmt.setObject(i++, d.getDocusucrea());
    }

    private void bindDetalle(PreparedStatement stmt, DocumentoDetalle d) throws SQLException {
        int i = 1;
        stmt.setLong(i++, d.getDoddocid());
        stmt.setInt(i++, d.getDodorden());
        stmt.setObject(i++, d.getDodproid());
        stmt.setString(i++, d.getDodcodigo());
        stmt.setString(i++, d.getDoddescri());
        stmt.setObject(i++, d.getDodunimed());
        stmt.setDouble(i++, d.getDodcantidad());
        stmt.setDouble(i++, d.getDodpreuni());
        stmt.setDouble(i++, d.getDoddescuni());
        stmt.setInt(i++, d.getDodafectiva());
        stmt.setInt(i++, d.getDodtasaiva());
        stmt.setDouble(i++, d.getDodpropiva() > 0 ? d.getDodpropiva() : 100.0);
        stmt.setDouble(i++, d.getDodbaseimp());
        stmt.setDouble(i++, d.getDodmontoiva());
        stmt.setDouble(i++, d.getDodsubtotal());
        stmt.setString(i++, d.getDodlote());
        stmt.setDate(i++, d.getDodfecvto() != null ? Date.valueOf(d.getDodfecvto()) : null);
    }

    // ---------- Mappings ----------

    private Documento mapDocumento(ResultSet rs) throws SQLException {
        Documento d = new Documento();
        d.setDocid(rs.getLong("docid"));
        d.setDoctipdoc(rs.getString("doctipdoc"));
        d.setDoctimbrado(rs.getLong("doctimbrado"));
        d.setDocestab(rs.getString("docestab"));
        d.setDocpunexp(rs.getString("docpunexp"));
        d.setDocnumero(rs.getInt("docnumero"));
        d.setDocnrocompleto(rs.getString("docnrocompleto"));
        d.setDocmodalid(rs.getString("docmodalid"));
        d.setDoccontingen(rs.getBoolean("doccontingen"));

        Timestamp fecemi = rs.getTimestamp("docfecemi");
        d.setDocfecemi(fecemi != null ? fecemi.toLocalDateTime() : null);
        Date fecvto = rs.getDate("docfecvto");
        d.setDocfecvto(fecvto != null ? fecvto.toLocalDate() : null);

        d.setDoccliid(rs.getLong("doccliid"));
        long doccajaap = rs.getLong("doccajaap");
        d.setDoccajaap(rs.wasNull() ? null : doccajaap);

        d.setDoclirazon(rs.getString("doclirazon"));
        d.setDocliruc(rs.getString("docliruc"));
        d.setDoclidirec(rs.getString("doclidirec"));

        d.setDoccondvta(rs.getString("doccondvta"));
        d.setDoccuotas(rs.getInt("doccuotas"));
        d.setDocmoneda(rs.getString("docmoneda"));
        d.setDoctipcambio(rs.getDouble("doctipcambio"));

        d.setDocexentas(rs.getDouble("docexentas"));
        d.setDocexoneradas(rs.getDouble("docexoneradas"));
        d.setDocgravada5(rs.getDouble("docgravada5"));
        d.setDocgravada10(rs.getDouble("docgravada10"));
        d.setDociva5(rs.getDouble("dociva5"));
        d.setDociva10(rs.getDouble("dociva10"));
        d.setDoctotiva(rs.getDouble("doctotiva"));
        d.setDoctotdesc(rs.getDouble("doctotdesc"));
        d.setDoctotal(rs.getDouble("doctotal"));

        d.setDocestado(rs.getString("docestado"));
        d.setDocmotanul(rs.getString("docmotanul"));
        Timestamp fecanul = rs.getTimestamp("docfecanul");
        d.setDocfecanul(fecanul != null ? fecanul.toLocalDateTime() : null);
        d.setDocusuanul((Integer) rs.getObject("docusuanul"));

        d.setDocobserva(rs.getString("docobserva"));
        Timestamp created = rs.getTimestamp("doccreated");
        d.setDoccreated(created != null ? created.toLocalDateTime() : null);
        Timestamp updated = rs.getTimestamp("docupdated");
        d.setDocupdated(updated != null ? updated.toLocalDateTime() : null);
        d.setDocusucrea((Integer) rs.getObject("docusucrea"));

        return d;
    }

    private DocumentoDetalle mapDetalle(ResultSet rs) throws SQLException {
        DocumentoDetalle d = new DocumentoDetalle();
        d.setDodid(rs.getLong("dodid"));
        d.setDoddocid(rs.getLong("doddocid"));
        d.setDodorden(rs.getInt("dodorden"));
        long dodproid = rs.getLong("dodproid");
        d.setDodproid(rs.wasNull() ? null : dodproid);
        d.setDodcodigo(rs.getString("dodcodigo"));
        d.setDoddescri(rs.getString("doddescri"));
        d.setDodunimed((Integer) rs.getObject("dodunimed"));
        d.setDodcantidad(rs.getDouble("dodcantidad"));
        d.setDodpreuni(rs.getDouble("dodpreuni"));
        d.setDoddescuni(rs.getDouble("doddescuni"));
        d.setDodafectiva(rs.getInt("dodafectiva"));
        d.setDodtasaiva(rs.getInt("dodtasaiva"));
        d.setDodpropiva(rs.getDouble("dodpropiva"));
        d.setDodbaseimp(rs.getDouble("dodbaseimp"));
        d.setDodmontoiva(rs.getDouble("dodmontoiva"));
        d.setDodsubtotal(rs.getDouble("dodsubtotal"));
        d.setDodlote(rs.getString("dodlote"));
        Date fecvto = rs.getDate("dodfecvto");
        d.setDodfecvto(fecvto != null ? fecvto.toLocalDate() : null);
        return d;
    }

    // ---------- helpers ----------

    private void rollback(Connection conn) {
        if (conn != null) {
            try { conn.rollback(); } catch (SQLException ex) { log.error("Error en rollback: ", ex); }
        }
    }

    private void close(Connection conn) {
        if (conn != null) {
            try { conn.close(); } catch (SQLException ex) { log.error("Error al cerrar conexión: ", ex); }
        }
    }
}
