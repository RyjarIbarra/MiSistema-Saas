package com.MiSistema.Implementacion;

import com.MiSistema.Connection.DataSourceManager;
import com.MiSistema.GlobalExceptionHandler.ResponseBuilder;
import com.MiSistema.Modelos.Pedido;
import com.MiSistema.Modelos.PedidoDetalle;
import com.MiSistema.ModelsDto.Banco.ChequeFiltro;
import com.MiSistema.ModelsDto.DefaultResponse;
import com.MiSistema.Services.Audit_LogService;
import com.MiSistema.Services.ClienteService;
import com.MiSistema.Services.PedidoService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;

import java.sql.*;
import java.util.ArrayList;
import java.util.List;

@Service
@RequiredArgsConstructor
@Slf4j
public class PedidoImpl implements PedidoService {

    private final DataSourceManager dsManager;
    // El alta/resolución de clientes vive en su propio dominio (ClienteImpl), se usa por inyección.
    private final ClienteService clienteService;
    // Historial del sistema: registra alta/edición/anulación/eliminación del pedido (misma transacción).
    private final Audit_LogService auditLogService;

    private static final String SELECT_BASE =
            "SELECT p.*, d.docnrocompleto " +
            "FROM public.pedido p " +
            "LEFT JOIN public.documento d ON d.docid = p.peddocid ";

    // ---------- LIST ----------
    @Override
    public ResponseEntity<DefaultResponse<Pedido>> list(ChequeFiltro filtro) {
        List<Pedido> lista = new ArrayList<>();
        long total;
        String texto = filtro.getTexto() != null ? filtro.getTexto() : "";
        String estado = filtro.getEstado() != null ? filtro.getEstado() : "";

        String where = "WHERE (p.pednumero::text ILIKE ? OR p.pedlirazon ILIKE ? OR p.pedliruc ILIKE ?) " +
                "AND (? = '' OR p.pedestado = ?) ";
        String sql = SELECT_BASE + where + "ORDER BY p.pedejercicio DESC, p.pednumero DESC LIMIT ? OFFSET ?";
        String countSql = "SELECT count(*) AS total FROM public.pedido p " + where;

        try (Connection conn = dsManager.getDataSource();
             PreparedStatement stmt = conn.prepareStatement(sql);
             PreparedStatement stmtC = conn.prepareStatement(countSql)) {

            String like = "%" + texto + "%";
            stmt.setString(1, like); stmt.setString(2, like); stmt.setString(3, like);
            stmt.setString(4, estado); stmt.setString(5, estado);
            stmt.setLong(6, filtro.getLimit()); stmt.setLong(7, filtro.getOffset());

            stmtC.setString(1, like); stmtC.setString(2, like); stmtC.setString(3, like);
            stmtC.setString(4, estado); stmtC.setString(5, estado);
            try (ResultSet rs = stmtC.executeQuery()) { rs.next(); total = rs.getLong("total"); }

            try (ResultSet rs = stmt.executeQuery()) {
                while (rs.next()) lista.add(mapRow(rs));
            }
            return ResponseBuilder.ok(lista, total);
        } catch (SQLException e) {
            log.error("SQLException list pedido: ", e);
            throw new RuntimeException(e);
        }
    }

    // ---------- GET BY ID ----------
    @Override
    public ResponseEntity<DefaultResponse<Pedido>> getById(long id) {
        try (Connection conn = dsManager.getDataSource()) {
            Pedido p = cargar(conn, id);
            if (p == null) return ResponseBuilder.error("Pedido no encontrado.");
            return ResponseBuilder.ok(p);
        } catch (SQLException e) {
            log.error("SQLException getById pedido: ", e);
            throw new RuntimeException(e);
        }
    }

    // ---------- CREAR ----------
    @Override
    public ResponseEntity<DefaultResponse<Pedido>> crear(Pedido p) {
        String error = validar(p);
        if (error != null) return ResponseBuilder.error(error);

        Connection conn = null;
        try {
            conn = dsManager.getDataSource();
            conn.setAutoCommit(false);

            int ejercicio = p.getPedfecha().getYear();
            int numero;
            try (PreparedStatement stmt = conn.prepareStatement("SELECT public.fn_pedido_siguiente_numero(?::smallint)")) {
                stmt.setInt(1, ejercicio);
                try (ResultSet rs = stmt.executeQuery()) { rs.next(); numero = rs.getInt(1); }
            }
            p.setPednumero(numero);
            p.setPedejercicio(ejercicio);

            resolverCliente(conn, p);
            calcularTotales(p);

            long pedid;
            try (PreparedStatement stmt = conn.prepareStatement("INSERT INTO public.pedido(" +
                    "pednumero, pedejercicio, pedfecha, pedcliid, pedlirazon, pedliruc, pedlidirec, " +
                    "pedcondvta, pedmoneda, pedtipcambio, peddepid, " +
                    "pedexentas, pedexoneradas, pedgravada5, pedgravada10, pediva5, pediva10, " +
                    "pedtotiva, pedtotdesc, pedtotal, pedestado, pedobserva, pedusucrea) " +
                    "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 'PENDIENTE', ?, ?) " +
                    "RETURNING pedid")) {
                bindCabecera(stmt, p);
                try (ResultSet rs = stmt.executeQuery()) { rs.next(); pedid = rs.getLong("pedid"); }
            }
            p.setPedid(pedid);
            insertarDetalle(conn, pedid, p.getDetalle());

            auditLogService.registrar(conn, "CREAR", "PEDIDO", pedid, "Pedidos", rotuloPedido(conn, pedid));

            conn.commit();
            return ResponseBuilder.ok(cargar(conn, pedid));
        } catch (SQLException e) {
            rollback(conn);
            log.error("SQLException crear pedido: ", e);
            throw new RuntimeException(e);
        } finally {
            close(conn);
        }
    }

    // ---------- ACTUALIZAR (solo PENDIENTE) ----------
    @Override
    public ResponseEntity<DefaultResponse<Pedido>> actualizar(Pedido p) {
        String error = validar(p);
        if (error != null) return ResponseBuilder.error(error);

        Connection conn = null;
        try {
            conn = dsManager.getDataSource();
            conn.setAutoCommit(false);

            try (PreparedStatement st = conn.prepareStatement(
                    "SELECT pedestado FROM public.pedido WHERE pedid = ? FOR UPDATE")) {
                st.setLong(1, p.getPedid());
                try (ResultSet rs = st.executeQuery()) {
                    if (!rs.next()) { conn.rollback(); return ResponseBuilder.error("Pedido no encontrado."); }
                    if (!"PENDIENTE".equals(rs.getString("pedestado"))) {
                        conn.rollback();
                        return ResponseBuilder.error("Solo se puede editar un pedido pendiente.");
                    }
                }
            }

            resolverCliente(conn, p);
            calcularTotales(p);

            try (PreparedStatement stmt = conn.prepareStatement("UPDATE public.pedido SET " +
                    "pedfecha=?, pedcliid=?, pedlirazon=?, pedliruc=?, pedlidirec=?, " +
                    "pedcondvta=?, pedmoneda=?, pedtipcambio=?, peddepid=?, " +
                    "pedexentas=?, pedexoneradas=?, pedgravada5=?, pedgravada10=?, pediva5=?, pediva10=?, " +
                    "pedtotiva=?, pedtotdesc=?, pedtotal=?, pedobserva=? WHERE pedid=?")) {
                int i = bindUpdate(stmt, p);
                stmt.setLong(i, p.getPedid());
                stmt.executeUpdate();
            }

            try (PreparedStatement del = conn.prepareStatement("DELETE FROM public.pedido_detalle WHERE pdpedid = ?")) {
                del.setLong(1, p.getPedid());
                del.executeUpdate();
            }
            insertarDetalle(conn, p.getPedid(), p.getDetalle());

            auditLogService.registrar(conn, "MODIFICAR", "PEDIDO", p.getPedid(), "Pedidos", rotuloPedido(conn, p.getPedid()));

            conn.commit();
            return ResponseBuilder.ok(cargar(conn, p.getPedid()));
        } catch (SQLException e) {
            rollback(conn);
            log.error("SQLException actualizar pedido: ", e);
            throw new RuntimeException(e);
        } finally {
            close(conn);
        }
    }

    // ---------- ANULAR ----------
    @Override
    public ResponseEntity<DefaultResponse<String>> anular(long id, String motivo, Integer usu) {
        Connection conn = null;
        try {
            conn = dsManager.getDataSource();
            conn.setAutoCommit(false);

            String estado;
            try (PreparedStatement st = conn.prepareStatement(
                    "SELECT pedestado FROM public.pedido WHERE pedid = ? FOR UPDATE")) {
                st.setLong(1, id);
                try (ResultSet rs = st.executeQuery()) {
                    if (!rs.next()) { conn.rollback(); return ResponseBuilder.error("Pedido no encontrado."); }
                    estado = rs.getString("pedestado");
                }
            }
            if ("FACTURADO".equals(estado)) { conn.rollback(); return ResponseBuilder.error("No se puede anular un pedido ya facturado."); }
            if ("ANULADO".equals(estado)) { conn.rollback(); return ResponseBuilder.error("El pedido ya está anulado."); }

            try (PreparedStatement st = conn.prepareStatement("UPDATE public.pedido SET " +
                    "pedestado='ANULADO', pedmotanul=?, pedfecanul=NOW(), pedusuanul=? WHERE pedid=?")) {
                st.setString(1, motivo);
                st.setObject(2, usu);
                st.setLong(3, id);
                st.executeUpdate();
            }
            auditLogService.registrar(conn, "ANULAR", "PEDIDO", id, "Pedidos",
                    rotuloPedido(conn, id) + " · Motivo: " + (motivo != null ? motivo : ""));
            conn.commit();
            return ResponseBuilder.ok("Pedido anulado.");
        } catch (SQLException e) {
            rollback(conn);
            log.error("SQLException anular pedido: ", e);
            throw new RuntimeException(e);
        } finally {
            close(conn);
        }
    }

    // ---------- ELIMINAR (solo PENDIENTE) ----------
    @Override
    public ResponseEntity<DefaultResponse<String>> eliminar(long id) {
        Connection conn = null;
        try {
            conn = dsManager.getDataSource();
            conn.setAutoCommit(false);

            String estado;
            try (PreparedStatement st = conn.prepareStatement(
                    "SELECT pedestado FROM public.pedido WHERE pedid = ? FOR UPDATE")) {
                st.setLong(1, id);
                try (ResultSet rs = st.executeQuery()) {
                    if (!rs.next()) { conn.rollback(); return ResponseBuilder.error("Pedido no encontrado."); }
                    estado = rs.getString("pedestado");
                }
            }
            if (!"PENDIENTE".equals(estado)) { conn.rollback(); return ResponseBuilder.error("Solo se puede eliminar un pedido pendiente."); }

            // El rótulo se arma antes del DELETE (después la fila ya no existe).
            String rotulo = rotuloPedido(conn, id);

            try (PreparedStatement st = conn.prepareStatement("DELETE FROM public.pedido WHERE pedid = ?")) {
                st.setLong(1, id);
                st.executeUpdate();
            }
            auditLogService.registrar(conn, "ELIMINAR", "PEDIDO", id, "Pedidos", rotulo);
            conn.commit();
            return ResponseBuilder.ok("Pedido eliminado.");
        } catch (SQLException e) {
            rollback(conn);
            log.error("SQLException eliminar pedido: ", e);
            throw new RuntimeException(e);
        } finally {
            close(conn);
        }
    }

    // ---------- MARCAR FACTURADO (dentro de la transacción de Facturación Venta) ----------
    @Override
    public void marcarFacturado(Connection conn, long pedid, long docid) throws SQLException {
        try (PreparedStatement st = conn.prepareStatement("UPDATE public.pedido SET " +
                "pedestado='FACTURADO', peddocid=? WHERE pedid=? AND pedestado='PENDIENTE'")) {
            st.setLong(1, docid);
            st.setLong(2, pedid);
            int filas = st.executeUpdate();
            if (filas == 0) {
                throw new SQLException("El pedido " + pedid + " no está pendiente (ya facturado o anulado).");
            }
        }
    }

    // ---------- Helpers ----------
    private String validar(Pedido p) {
        if (p.getPedfecha() == null) return "La fecha es obligatoria.";
        if (p.getPedmoneda() == null || p.getPedmoneda().isBlank()) return "La moneda es obligatoria.";
        boolean sinCliente = p.getPedcliid() <= 0
                && (p.getPedliruc() == null || p.getPedliruc().isBlank())
                && (p.getPedlirazon() == null || p.getPedlirazon().isBlank());
        if (sinCliente) return "El cliente es obligatorio.";
        if (p.getDetalle() == null || p.getDetalle().isEmpty()) return "Agregá al menos un producto.";
        return null;
    }

    // Resuelve/crea el cliente por RUC si no vino un id (mismo criterio que Facturación Venta).
    private void resolverCliente(Connection conn, Pedido p) throws SQLException {
        if (p.getPedcliid() > 0) return;
        long cliid = clienteService.resolverClienteId(conn, p.getPedliruc(), p.getPedlirazon());
        p.setPedcliid(cliid);
    }

    private void calcularTotales(Pedido p) {
        boolean pyg = "PYG".equalsIgnoreCase(p.getPedmoneda());
        double exentas = 0, exoneradas = 0, grav5 = 0, grav10 = 0, iva5 = 0, iva10 = 0, total = 0;
        int orden = 1;
        for (PedidoDetalle d : p.getDetalle()) {
            double subtotal = round2(d.getPdcantidad() * d.getPdprecio());
            int tasa = d.getPdtasaiva();
            int afectiva = d.getPdafectiva();
            double base = 0, iva = 0, prop = 0;

            if (afectiva == 2) {                       // exonerada
                exoneradas += subtotal;
            } else if (tasa == 5 || tasa == 10) {      // gravada
                afectiva = 1; prop = 100;
                base = round2(subtotal / (1 + tasa / 100.0));
                iva = round2(subtotal - base);
                if (tasa == 5) { grav5 += base; iva5 += iva; } else { grav10 += base; iva10 += iva; }
            } else {                                   // exenta
                afectiva = 3;
            }
            total += subtotal;

            d.setPdorden(orden++);
            d.setPdafectiva(afectiva);
            d.setPdpropiva(prop);
            d.setPdbaseimp(base);
            d.setPdmontoiva(iva);
            d.setPdsubtotal(subtotal);
        }
        p.setPedexentas(esc(exentas, pyg));
        p.setPedexoneradas(esc(exoneradas, pyg));
        p.setPedgravada5(esc(grav5, pyg));
        p.setPedgravada10(esc(grav10, pyg));
        p.setPediva5(esc(iva5, pyg));
        p.setPediva10(esc(iva10, pyg));
        p.setPedtotiva(esc(iva5 + iva10, pyg));
        p.setPedtotdesc(0);
        p.setPedtotal(esc(total, pyg));
    }

    private static double round2(double v) { return Math.round(v * 100.0) / 100.0; }
    private static double esc(double v, boolean pyg) { return pyg ? Math.round(v) : round2(v); }

    private int bindCabecera(PreparedStatement stmt, Pedido p) throws SQLException {
        int i = 1;
        stmt.setInt(i++, p.getPednumero());
        stmt.setInt(i++, p.getPedejercicio());
        stmt.setDate(i++, Date.valueOf(p.getPedfecha()));
        stmt.setLong(i++, p.getPedcliid());
        stmt.setString(i++, p.getPedlirazon());
        stmt.setString(i++, p.getPedliruc());
        stmt.setString(i++, p.getPedlidirec());
        stmt.setString(i++, p.getPedcondvta() != null ? p.getPedcondvta() : "C");
        stmt.setString(i++, p.getPedmoneda());
        stmt.setDouble(i++, p.getPedtipcambio() > 0 ? p.getPedtipcambio() : 1);
        stmt.setObject(i++, p.getPeddepid());
        stmt.setDouble(i++, p.getPedexentas());
        stmt.setDouble(i++, p.getPedexoneradas());
        stmt.setDouble(i++, p.getPedgravada5());
        stmt.setDouble(i++, p.getPedgravada10());
        stmt.setDouble(i++, p.getPediva5());
        stmt.setDouble(i++, p.getPediva10());
        stmt.setDouble(i++, p.getPedtotiva());
        stmt.setDouble(i++, p.getPedtotdesc());
        stmt.setDouble(i++, p.getPedtotal());
        stmt.setString(i++, p.getPedobserva());
        stmt.setObject(i++, p.getPedusucrea());
        return i;
    }

    private int bindUpdate(PreparedStatement stmt, Pedido p) throws SQLException {
        int i = 1;
        stmt.setDate(i++, Date.valueOf(p.getPedfecha()));
        stmt.setLong(i++, p.getPedcliid());
        stmt.setString(i++, p.getPedlirazon());
        stmt.setString(i++, p.getPedliruc());
        stmt.setString(i++, p.getPedlidirec());
        stmt.setString(i++, p.getPedcondvta() != null ? p.getPedcondvta() : "C");
        stmt.setString(i++, p.getPedmoneda());
        stmt.setDouble(i++, p.getPedtipcambio() > 0 ? p.getPedtipcambio() : 1);
        stmt.setObject(i++, p.getPeddepid());
        stmt.setDouble(i++, p.getPedexentas());
        stmt.setDouble(i++, p.getPedexoneradas());
        stmt.setDouble(i++, p.getPedgravada5());
        stmt.setDouble(i++, p.getPedgravada10());
        stmt.setDouble(i++, p.getPediva5());
        stmt.setDouble(i++, p.getPediva10());
        stmt.setDouble(i++, p.getPedtotiva());
        stmt.setDouble(i++, p.getPedtotdesc());
        stmt.setDouble(i++, p.getPedtotal());
        stmt.setString(i++, p.getPedobserva());
        return i;
    }

    /** Rótulo legible del pedido para el historial: "Pedido Nº/ejercicio · Cliente · moneda total". */
    private String rotuloPedido(Connection conn, long pedid) throws SQLException {
        try (PreparedStatement st = conn.prepareStatement(
                "SELECT pednumero, pedejercicio, pedlirazon, pedmoneda, pedtotal FROM public.pedido WHERE pedid = ?")) {
            st.setLong(1, pedid);
            try (ResultSet rs = st.executeQuery()) {
                if (!rs.next()) return "Pedido #" + pedid;
                String razon = rs.getString("pedlirazon");
                return "Pedido " + rs.getInt("pednumero") + "/" + rs.getInt("pedejercicio") +
                        " · " + (razon != null ? razon : "") +
                        " · " + rs.getString("pedmoneda") + " " + rs.getBigDecimal("pedtotal");
            }
        }
    }

    private void insertarDetalle(Connection conn, long pedid, List<PedidoDetalle> detalle) throws SQLException {
        if (detalle == null || detalle.isEmpty()) return;
        try (PreparedStatement stmt = conn.prepareStatement("INSERT INTO public.pedido_detalle(" +
                "pdpedid, pdorden, pdproid, pdcodigo, pddescri, pdcantidad, pdprecio, " +
                "pdafectiva, pdtasaiva, pdpropiva, pdbaseimp, pdmontoiva, pdsubtotal) " +
                "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)")) {
            int orden = 1;
            for (PedidoDetalle d : detalle) {
                int i = 1;
                stmt.setLong(i++, pedid);
                stmt.setInt(i++, d.getPdorden() > 0 ? d.getPdorden() : orden);
                stmt.setObject(i++, d.getPdproid() != null && d.getPdproid() > 0 ? d.getPdproid() : null);
                stmt.setString(i++, d.getPdcodigo());
                stmt.setString(i++, d.getPddescri());
                stmt.setDouble(i++, d.getPdcantidad());
                stmt.setDouble(i++, d.getPdprecio());
                stmt.setInt(i++, d.getPdafectiva());
                stmt.setInt(i++, d.getPdtasaiva());
                stmt.setDouble(i++, d.getPdpropiva());
                stmt.setDouble(i++, d.getPdbaseimp());
                stmt.setDouble(i++, d.getPdmontoiva());
                stmt.setDouble(i++, d.getPdsubtotal());
                stmt.addBatch();
                orden++;
            }
            stmt.executeBatch();
        }
    }

    private Pedido cargar(Connection conn, long id) throws SQLException {
        Pedido p;
        try (PreparedStatement st = conn.prepareStatement(SELECT_BASE + "WHERE p.pedid = ?")) {
            st.setLong(1, id);
            try (ResultSet rs = st.executeQuery()) {
                if (!rs.next()) return null;
                p = mapRow(rs);
            }
        }
        List<PedidoDetalle> det = new ArrayList<>();
        try (PreparedStatement st = conn.prepareStatement(
                "SELECT * FROM public.pedido_detalle WHERE pdpedid = ? ORDER BY pdorden")) {
            st.setLong(1, id);
            try (ResultSet rs = st.executeQuery()) {
                while (rs.next()) det.add(mapDet(rs));
            }
        }
        p.setDetalle(det);
        return p;
    }

    private Pedido mapRow(ResultSet rs) throws SQLException {
        Pedido p = new Pedido();
        p.setPedid(rs.getLong("pedid"));
        p.setPednumero(rs.getInt("pednumero"));
        p.setPedejercicio(rs.getInt("pedejercicio"));
        Date f = rs.getDate("pedfecha");
        p.setPedfecha(f != null ? f.toLocalDate() : null);
        p.setPedcliid(rs.getLong("pedcliid"));
        p.setPedlirazon(rs.getString("pedlirazon"));
        p.setPedliruc(rs.getString("pedliruc"));
        p.setPedlidirec(rs.getString("pedlidirec"));
        p.setPedcondvta(rs.getString("pedcondvta"));
        p.setPedmoneda(rs.getString("pedmoneda"));
        p.setPedtipcambio(rs.getDouble("pedtipcambio"));
        p.setPeddepid((Long) rs.getObject("peddepid"));
        p.setPedexentas(rs.getDouble("pedexentas"));
        p.setPedexoneradas(rs.getDouble("pedexoneradas"));
        p.setPedgravada5(rs.getDouble("pedgravada5"));
        p.setPedgravada10(rs.getDouble("pedgravada10"));
        p.setPediva5(rs.getDouble("pediva5"));
        p.setPediva10(rs.getDouble("pediva10"));
        p.setPedtotiva(rs.getDouble("pedtotiva"));
        p.setPedtotdesc(rs.getDouble("pedtotdesc"));
        p.setPedtotal(rs.getDouble("pedtotal"));
        p.setPedestado(rs.getString("pedestado"));
        p.setPeddocid((Long) rs.getObject("peddocid"));
        p.setPedobserva(rs.getString("pedobserva"));
        p.setPedmotanul(rs.getString("pedmotanul"));
        Timestamp fa = rs.getTimestamp("pedfecanul");
        p.setPedfecanul(fa != null ? fa.toLocalDateTime() : null);
        p.setPedusuanul((Integer) rs.getObject("pedusuanul"));
        Timestamp cr = rs.getTimestamp("pedcreated");
        p.setPedcreated(cr != null ? cr.toLocalDateTime() : null);
        p.setPedusucrea((Integer) rs.getObject("pedusucrea"));
        p.setDocnrocompleto(rs.getString("docnrocompleto"));
        return p;
    }

    private PedidoDetalle mapDet(ResultSet rs) throws SQLException {
        PedidoDetalle d = new PedidoDetalle();
        d.setPdid(rs.getLong("pdid"));
        d.setPdpedid(rs.getLong("pdpedid"));
        d.setPdorden(rs.getInt("pdorden"));
        // pdproid es INTEGER en la BD (FK a producto.proid); getObject devuelve Integer.
        long proid = rs.getLong("pdproid");
        d.setPdproid(rs.wasNull() ? null : proid);
        d.setPdcodigo(rs.getString("pdcodigo"));
        d.setPddescri(rs.getString("pddescri"));
        d.setPdcantidad(rs.getDouble("pdcantidad"));
        d.setPdprecio(rs.getDouble("pdprecio"));
        d.setPdafectiva(rs.getInt("pdafectiva"));
        d.setPdtasaiva(rs.getInt("pdtasaiva"));
        d.setPdpropiva(rs.getDouble("pdpropiva"));
        d.setPdbaseimp(rs.getDouble("pdbaseimp"));
        d.setPdmontoiva(rs.getDouble("pdmontoiva"));
        d.setPdsubtotal(rs.getDouble("pdsubtotal"));
        return d;
    }

    private void rollback(Connection conn) {
        if (conn != null) try { conn.rollback(); } catch (SQLException ex) { log.error("rollback: ", ex); }
    }

    private void close(Connection conn) {
        if (conn != null) try { conn.close(); } catch (SQLException ex) { log.error("close: ", ex); }
    }
}
