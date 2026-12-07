package com.MiSistema.Implementacion;

import com.MiSistema.Connection.DataSourceManager;
import com.MiSistema.GlobalExceptionHandler.ResponseBuilder;
import com.MiSistema.Modelos.ChequePropio;
import com.MiSistema.Modelos.Compra;
import com.MiSistema.Modelos.CompraCuota;
import com.MiSistema.Modelos.CompraDetalle;
import com.MiSistema.Modelos.CompraMedio;
import com.MiSistema.Modelos.Efectivo;
import com.MiSistema.Modelos.MovimientoBancario;
import com.MiSistema.Modelos.MovimientoStock;
import com.MiSistema.ModelsDto.Banco.ChequeFiltro;
import com.MiSistema.ModelsDto.Compra.CuotaCompraPendienteDto;
import com.MiSistema.ModelsDto.DefaultResponse;
import com.MiSistema.Services.ChequePropioService;
import com.MiSistema.Services.CompraService;
import com.MiSistema.Services.EfectivoService;
import com.MiSistema.Services.MovimientoBancarioService;
import com.MiSistema.Services.MovimientoStockService;
import com.MiSistema.Services.ProductoService;
import com.MiSistema.Services.ProveedorService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.*;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
@Slf4j
public class CompraImpl implements CompraService {

    private final DataSourceManager dsManager;
    private final MovimientoStockService movimientoStockService;   // mueve el stock por depósito
    private final ProductoService productoService;                 // actualiza el costeo del producto
    private final ProveedorService proveedorService;               // resuelve/crea el proveedor por RUC
    // Instrumentos del pago de una compra a CONTADO (creados en la misma transacción de la confirmación).
    private final MovimientoBancarioService movimientoBancarioService;
    private final ChequePropioService chequePropioService;
    private final EfectivoService efectivoService;

    private static final String ORIGEN_COMPRA = "FC";   // Facturación Compra (ya sembrado en 'origen')
    private static final String SELECT_BASE =
            "SELECT c.*, d.depnom AS depnombre FROM public.compra c " +
            "LEFT JOIN public.deposito d ON d.depid = c.compdepid ";

    @Override
    public ResponseEntity<DefaultResponse<Compra>> list(ChequeFiltro f) {
        List<Compra> lista = new ArrayList<>();
        long total = 0;
        String texto = f.getTexto() != null ? f.getTexto() : "";
        String estado = f.getEstado() != null ? f.getEstado() : "";
        String where = "WHERE (? = '' OR c.compestado = ?) " +
                "AND (c.compnumero::text ILIKE ? OR c.compprvrazon ILIKE ? OR COALESCE(c.compnrocomp::text,'') ILIKE ?) ";
        String sql = SELECT_BASE + where + "ORDER BY c.compejercicio DESC, c.compnumero DESC LIMIT ? OFFSET ?";
        String countSql = "SELECT count(*) AS c FROM public.compra c " + where;
        try (Connection conn = dsManager.getDataSource();
             PreparedStatement stmt = conn.prepareStatement(sql);
             PreparedStatement cst = conn.prepareStatement(countSql)) {
            bindList(stmt, estado, texto); stmt.setLong(6, f.getLimit()); stmt.setLong(7, f.getOffset());
            bindList(cst, estado, texto);
            try (ResultSet rs = cst.executeQuery()) { rs.next(); total = rs.getLong("c"); }
            try (ResultSet rs = stmt.executeQuery()) { while (rs.next()) lista.add(mapRow(rs)); }
            return ResponseBuilder.ok(lista, total);
        } catch (SQLException e) {
            log.error("SQLException list compra: ", e);
            throw new RuntimeException(e);
        }
    }

    private void bindList(PreparedStatement stmt, String estado, String texto) throws SQLException {
        stmt.setString(1, estado); stmt.setString(2, estado);
        stmt.setString(3, "%" + texto + "%"); stmt.setString(4, "%" + texto + "%"); stmt.setString(5, "%" + texto + "%");
    }

    @Override
    public ResponseEntity<DefaultResponse<Compra>> getById(long id) {
        try (Connection conn = dsManager.getDataSource()) {
            Compra c = cargar(conn, id);
            if (c == null) return ResponseBuilder.error("Compra no encontrada.");
            return ResponseBuilder.ok(c);
        } catch (SQLException e) {
            log.error("SQLException getById compra: ", e);
            throw new RuntimeException(e);
        }
    }

    @Override
    public ResponseEntity<DefaultResponse<Compra>> crear(Compra c) {
        String err = validar(c);
        if (err != null) return ResponseBuilder.error(err, HttpStatus.BAD_REQUEST);
        Connection conn = null;
        try {
            conn = dsManager.getDataSource();
            conn.setAutoCommit(false);

            int ejercicio = c.getCompfecha().getYear();
            int numero;
            try (PreparedStatement stmt = conn.prepareStatement("SELECT public.fn_compra_siguiente_numero(?::smallint)")) {
                stmt.setInt(1, ejercicio);
                try (ResultSet rs = stmt.executeQuery()) { rs.next(); numero = rs.getInt(1); }
            }
            resolverProveedor(conn, c);        // crea el proveedor por RUC si vino del padrón (compprvid = 0)
            completarSnapshotProveedor(conn, c);
            calcularTotales(c);   // llena base/iva por línea y los totales de la cabecera

            long compraid;
            try (PreparedStatement stmt = conn.prepareStatement("INSERT INTO public.compra(" +
                    "compnumero, compejercicio, compfecha, compprvid, compprvrazon, compprvruc, comptipdoc, comptimbrado, " +
                    "compestab, comppunexp, compnrocomp, compfecvto, compelectronica, compcondicion, compcuotas, compentrega, compmoneda, comptipcambio, compdepid, " +
                    "compgrav10, compiva10, compgrav5, compiva5, compexenta, comptotal, compobserva, compusucrea) " +
                    "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?);",
                    PreparedStatement.RETURN_GENERATED_KEYS)) {
                int i = 1;
                stmt.setInt(i++, numero);
                stmt.setInt(i++, ejercicio);
                stmt.setDate(i++, Date.valueOf(c.getCompfecha()));
                stmt.setLong(i++, c.getCompprvid());
                stmt.setString(i++, c.getCompprvrazon());
                stmt.setString(i++, blankToNull(c.getCompprvruc()));
                stmt.setString(i++, c.getComptipdoc() != null ? c.getComptipdoc() : "FAC");
                stmt.setString(i++, blankToNull(c.getComptimbrado()));
                stmt.setString(i++, blankToNull(c.getCompestab()));
                stmt.setString(i++, blankToNull(c.getComppunexp()));
                stmt.setObject(i++, c.getCompnrocomp());
                stmt.setDate(i++, c.getCompfecvto() != null ? Date.valueOf(c.getCompfecvto()) : null);
                stmt.setBoolean(i++, c.isCompelectronica());
                stmt.setString(i++, c.getCompcondicion() != null ? c.getCompcondicion() : "CONTADO");
                stmt.setInt(i++, "CREDITO".equalsIgnoreCase(c.getCompcondicion()) ? Math.max(0, c.getCompcuotas()) : 0);
                stmt.setBigDecimal(i++, "CREDITO".equalsIgnoreCase(c.getCompcondicion()) ? BigDecimal.valueOf(c.getCompentrega()) : BigDecimal.ZERO);
                stmt.setString(i++, c.getCompmoneda());
                stmt.setBigDecimal(i++, tc(c));
                stmt.setLong(i++, c.getCompdepid());
                stmt.setBigDecimal(i++, c.getCompgrav10());
                stmt.setBigDecimal(i++, c.getCompiva10());
                stmt.setBigDecimal(i++, c.getCompgrav5());
                stmt.setBigDecimal(i++, c.getCompiva5());
                stmt.setBigDecimal(i++, c.getCompexenta());
                stmt.setBigDecimal(i++, c.getComptotal());
                stmt.setString(i++, blankToNull(c.getCompobserva()));
                stmt.setObject(i, c.getCompusucrea());
                stmt.execute();
                try (ResultSet rs = stmt.getGeneratedKeys()) { rs.next(); compraid = rs.getLong("compraid"); }
            }
            insertarDetalle(conn, compraid, c);
            conn.commit();
            return ResponseBuilder.ok(cargar(conn, compraid));
        } catch (SQLException e) {
            rollback(conn);
            log.error("SQLException crear compra: ", e);
            return ResponseBuilder.error("No se pudo crear la compra: " + e.getMessage(), HttpStatus.BAD_REQUEST);
        } finally {
            close(conn);
        }
    }

    @Override
    public ResponseEntity<DefaultResponse<Compra>> actualizar(Compra c) {
        if (c.getCompraid() <= 0) return ResponseBuilder.error("Compra no indicada.", HttpStatus.BAD_REQUEST);
        String err = validar(c);
        if (err != null) return ResponseBuilder.error(err, HttpStatus.BAD_REQUEST);
        Connection conn = null;
        try {
            conn = dsManager.getDataSource();
            conn.setAutoCommit(false);
            String estado;
            try (PreparedStatement stmt = conn.prepareStatement("SELECT compestado FROM public.compra WHERE compraid = ? FOR UPDATE")) {
                stmt.setLong(1, c.getCompraid());
                try (ResultSet rs = stmt.executeQuery()) {
                    if (!rs.next()) { rollback(conn); return ResponseBuilder.error("Compra no encontrada.", HttpStatus.BAD_REQUEST); }
                    estado = rs.getString("compestado");
                }
            }
            if (!"BORRADOR".equals(estado)) { rollback(conn); return ResponseBuilder.error("Solo se puede editar una compra en BORRADOR.", HttpStatus.BAD_REQUEST); }

            resolverProveedor(conn, c);        // crea el proveedor por RUC si vino del padrón (compprvid = 0)
            calcularTotales(c);
            try (PreparedStatement stmt = conn.prepareStatement("DELETE FROM public.compra_detalle WHERE cdcompraid = ?")) { stmt.setLong(1, c.getCompraid()); stmt.executeUpdate(); }
            try (PreparedStatement stmt = conn.prepareStatement("UPDATE public.compra SET " +
                    "compfecha=?, compprvid=?, comptipdoc=?, comptimbrado=?, compestab=?, comppunexp=?, compnrocomp=?, compfecvto=?, compelectronica=?, " +
                    "compcondicion=?, compcuotas=?, compentrega=?, compmoneda=?, comptipcambio=?, compdepid=?, compgrav10=?, compiva10=?, compgrav5=?, compiva5=?, " +
                    "compexenta=?, comptotal=?, compobserva=? WHERE compraid=?")) {
                int i = 1;
                stmt.setDate(i++, Date.valueOf(c.getCompfecha()));
                stmt.setLong(i++, c.getCompprvid());
                stmt.setString(i++, c.getComptipdoc() != null ? c.getComptipdoc() : "FAC");
                stmt.setString(i++, blankToNull(c.getComptimbrado()));
                stmt.setString(i++, blankToNull(c.getCompestab()));
                stmt.setString(i++, blankToNull(c.getComppunexp()));
                stmt.setObject(i++, c.getCompnrocomp());
                stmt.setDate(i++, c.getCompfecvto() != null ? Date.valueOf(c.getCompfecvto()) : null);
                stmt.setBoolean(i++, c.isCompelectronica());
                stmt.setString(i++, c.getCompcondicion() != null ? c.getCompcondicion() : "CONTADO");
                stmt.setInt(i++, "CREDITO".equalsIgnoreCase(c.getCompcondicion()) ? Math.max(0, c.getCompcuotas()) : 0);
                stmt.setBigDecimal(i++, "CREDITO".equalsIgnoreCase(c.getCompcondicion()) ? BigDecimal.valueOf(c.getCompentrega()) : BigDecimal.ZERO);
                stmt.setString(i++, c.getCompmoneda());
                stmt.setBigDecimal(i++, tc(c));
                stmt.setLong(i++, c.getCompdepid());
                stmt.setBigDecimal(i++, c.getCompgrav10());
                stmt.setBigDecimal(i++, c.getCompiva10());
                stmt.setBigDecimal(i++, c.getCompgrav5());
                stmt.setBigDecimal(i++, c.getCompiva5());
                stmt.setBigDecimal(i++, c.getCompexenta());
                stmt.setBigDecimal(i++, c.getComptotal());
                stmt.setString(i++, blankToNull(c.getCompobserva()));
                stmt.setLong(i, c.getCompraid());
                stmt.executeUpdate();
            }
            insertarDetalle(conn, c.getCompraid(), c);
            conn.commit();
            return ResponseBuilder.ok(cargar(conn, c.getCompraid()));
        } catch (SQLException e) {
            rollback(conn);
            log.error("SQLException actualizar compra: ", e);
            return ResponseBuilder.error("No se pudo actualizar la compra: " + e.getMessage(), HttpStatus.BAD_REQUEST);
        } finally {
            close(conn);
        }
    }

    @Override
    public ResponseEntity<DefaultResponse<String>> confirmar(long id, Integer usu, List<CompraMedio> medios) {
        Connection conn = null;
        try {
            conn = dsManager.getDataSource();
            conn.setAutoCommit(false);
            Compra c = cargar(conn, id);
            if (c == null) { rollback(conn); return ResponseBuilder.error("Compra no encontrada.", HttpStatus.BAD_REQUEST); }
            if (!"BORRADOR".equals(c.getCompestado())) { rollback(conn); return ResponseBuilder.error("Solo se confirma una compra en BORRADOR.", HttpStatus.BAD_REQUEST); }
            if (c.getDetalles() == null || c.getDetalles().isEmpty()) { rollback(conn); return ResponseBuilder.error("La compra no tiene ítems.", HttpStatus.BAD_REQUEST); }

            actualizarCostos(conn, c);        // costeo del producto: usa el stock PREVIO, antes de mover
            moverStock(conn, c, "ENTRADA");   // ingresa la mercadería
            generarCuotasCredito(conn, c);    // cuentas por pagar si es a crédito
            crearMediosContado(conn, c, medios); // si es a contado, paga en el acto (instrumentos)
            try (PreparedStatement stmt = conn.prepareStatement("UPDATE public.compra SET compestado = 'CONFIRMADA' WHERE compraid = ?")) {
                stmt.setLong(1, id); stmt.executeUpdate();
            }
            conn.commit();
            return ResponseBuilder.ok("Compra confirmada; el stock fue actualizado.");
        } catch (IllegalArgumentException e) {
            rollback(conn);
            return ResponseBuilder.error(e.getMessage(), HttpStatus.BAD_REQUEST);
        } catch (SQLException e) {
            rollback(conn);
            log.error("SQLException confirmar compra: ", e);
            return ResponseBuilder.error("No se pudo confirmar la compra: " + e.getMessage(), HttpStatus.BAD_REQUEST);
        } finally {
            close(conn);
        }
    }

    @Override
    public ResponseEntity<DefaultResponse<String>> anular(long id, String motivo, Integer usu) {
        if (motivo == null || motivo.isBlank()) return ResponseBuilder.error("El motivo de anulación es obligatorio.", HttpStatus.BAD_REQUEST);
        Connection conn = null;
        try {
            conn = dsManager.getDataSource();
            conn.setAutoCommit(false);
            Compra c = cargar(conn, id);
            if (c == null) { rollback(conn); return ResponseBuilder.error("Compra no encontrada.", HttpStatus.BAD_REQUEST); }
            if ("ANULADA".equals(c.getCompestado())) { rollback(conn); return ResponseBuilder.error("La compra ya está anulada.", HttpStatus.BAD_REQUEST); }

            boolean estabaConfirmada = "CONFIRMADA".equals(c.getCompestado());
            if (estabaConfirmada) {
                // Si está imputada en alguna orden de pago, no se anula (rompería la cuenta por pagar).
                try (PreparedStatement stmt = conn.prepareStatement(
                        "SELECT 1 FROM public.orden_pago_imputacion i JOIN public.orden_pago o ON o.opaid = i.opiopaid " +
                        "WHERE i.opidocid = ? AND o.opaestado <> 'ANULADA' LIMIT 1")) {
                    stmt.setLong(1, id);
                    try (ResultSet rs = stmt.executeQuery()) {
                        if (rs.next()) { rollback(conn); return ResponseBuilder.error("La compra está imputada en una orden de pago; no se puede anular.", HttpStatus.BAD_REQUEST); }
                    }
                }
                moverStock(conn, c, "SALIDA");   // revierte el ingreso
                revertirMediosContado(conn, id); // revierte el pago de contado (instrumentos), si lo tenía
                // Si alguna cuota ya tiene pagos aplicados, no se puede anular: revertir primero el pago.
                try (PreparedStatement stmt = conn.prepareStatement(
                        "SELECT 1 FROM public.compra_cuota WHERE ccucompraid = ? AND ccusaldo < ccumonto LIMIT 1")) {
                    stmt.setLong(1, id);
                    try (ResultSet rs = stmt.executeQuery()) {
                        if (rs.next()) { rollback(conn); return ResponseBuilder.error("La compra tiene cuotas con pagos aplicados; revertí los pagos antes de anular.", HttpStatus.BAD_REQUEST); }
                    }
                }
                // Anular las cuotas pendientes (cuentas por pagar).
                try (PreparedStatement stmt = conn.prepareStatement(
                        "UPDATE public.compra_cuota SET ccuestado = 'ANULADA' WHERE ccucompraid = ? AND ccuestado <> 'ANULADA'")) {
                    stmt.setLong(1, id); stmt.executeUpdate();
                }
            }
            try (PreparedStatement stmt = conn.prepareStatement("UPDATE public.compra SET " +
                    "compestado = 'ANULADA', compmotanul = ?, compfecanul = NOW(), compusuanul = ? WHERE compraid = ?")) {
                stmt.setString(1, motivo); stmt.setObject(2, usu); stmt.setLong(3, id);
                stmt.executeUpdate();
            }
            conn.commit();
            return ResponseBuilder.ok(estabaConfirmada ? "Compra anulada; el stock fue revertido." : "Compra anulada.");
        } catch (SQLException e) {
            rollback(conn);
            log.error("SQLException anular compra: ", e);
            return ResponseBuilder.error("No se pudo anular la compra: " + e.getMessage(), HttpStatus.BAD_REQUEST);
        } finally {
            close(conn);
        }
    }

    @Override
    public ResponseEntity<DefaultResponse<String>> eliminar(long id) {
        try (Connection conn = dsManager.getDataSource();
             PreparedStatement stmt = conn.prepareStatement("DELETE FROM public.compra WHERE compraid = ? AND compestado = 'BORRADOR';")) {
            stmt.setLong(1, id);
            if (stmt.executeUpdate() == 0) return ResponseBuilder.error("Solo se elimina una compra en BORRADOR.", HttpStatus.BAD_REQUEST);
            return ResponseBuilder.ok("Compra eliminada.");
        } catch (SQLException e) {
            log.error("SQLException eliminar compra: ", e);
            return ResponseBuilder.error("No se pudo eliminar la compra: " + e.getMessage(), HttpStatus.BAD_REQUEST);
        }
    }

    // ---------------- costeo ----------------
    // Agrupa el detalle por producto y delega en ProductoImpl (dueño de la tabla producto)
    // la actualización de costo_ultimo y costo_promedio. Se llama ANTES de moverStock para
    // que el CMP pondere contra el stock previo a la compra.
    // Nota v1: asume que los cdcosto están en una misma moneda; la conversión queda pendiente.
    // ---------- Pago de contado (medios: efectivo egreso / transferencia egreso / cheque propio) ----------

    /**
     * Paga en el acto una compra a CONTADO creando los instrumentos de cada medio (efectivo egreso /
     * movimiento bancario TRE / cheque propio emitido) y la fila de compra_medio, en la misma transacción
     * de la confirmación. Los medios son obligatorios y deben sumar el total.
     */
    private void crearMediosContado(Connection conn, Compra c, List<CompraMedio> medios) throws SQLException {
        if (!"CONTADO".equalsIgnoreCase(c.getCompcondicion())) return;

        double total = Math.round(c.getComptotal().doubleValue() * 100.0) / 100.0;
        if (medios == null || medios.isEmpty()) {
            throw new IllegalArgumentException("Una compra a contado requiere el detalle de pago (formas de pago).");
        }
        double suma = 0;
        for (CompraMedio m : medios) {
            if (m.getCmimporte() <= 0) throw new IllegalArgumentException("El importe de cada forma de pago debe ser mayor a cero.");
            if ("TRANSFERENCIA".equals(m.getCmforma()) && (m.getCbaid() == null || m.getCbaid() <= 0))
                throw new IllegalArgumentException("Elegí la cuenta bancaria de la transferencia.");
            if ("CHEQUE".equals(m.getCmforma()) && (m.getChqid() == null || m.getChqid() <= 0 || m.getCbaid() == null || m.getCbaid() <= 0 || m.getFecemi() == null))
                throw new IllegalArgumentException("Completá los datos del cheque (chequera, cuenta y fecha de emisión).");
            suma += m.getCmimporte();
        }
        if (Math.abs(Math.round(suma * 100.0) / 100.0 - total) > 0.01) {
            throw new IllegalArgumentException("El total de las formas de pago no coincide con el total de la compra.");
        }

        String moneda = c.getCompmoneda() != null ? c.getCompmoneda() : "PYG";
        String concepto = "Compra contado" + (c.getCompprvrazon() != null ? " - " + c.getCompprvrazon() : "");
        String ref = "Compra " + c.getCompnumero();
        LocalDate fecha = c.getCompfecha() != null ? c.getCompfecha() : LocalDate.now();

        try (PreparedStatement st = conn.prepareStatement("INSERT INTO public.compra_medio(" +
                "cmcompraid, cmforma, cmimporte, cmmbaid, cmchpid, cmefid) VALUES (?, ?, ?, ?, ?, ?)")) {
            for (CompraMedio m : medios) {
                Long mbaid = null, chpid = null, efid = null;
                BigDecimal imp = BigDecimal.valueOf(m.getCmimporte());
                switch (m.getCmforma()) {
                    case "EFECTIVO": {
                        Efectivo e = new Efectivo();
                        e.setEforigen("COMPRA");
                        e.setEfidref(c.getCompraid());
                        e.setEftipo("EGRESO");
                        e.setEffecha(fecha);
                        e.setEfmonto(m.getCmimporte());
                        e.setEfmoneda(moneda);
                        e.setEfconcepto(concepto);
                        e.setEfusucrea(c.getCompusucrea());
                        efid = efectivoService.registrarInterno(conn, e);
                        break;
                    }
                    case "TRANSFERENCIA": {
                        MovimientoBancario mov = new MovimientoBancario();
                        mov.setMbacbaid(m.getCbaid());
                        mov.setMbatipo("TRE");
                        mov.setMbafecha(fecha);
                        mov.setMbaimporte(imp);
                        mov.setMbaconcepto(concepto);
                        mov.setMbarefext((m.getReferencia() != null && !m.getReferencia().isBlank()) ? m.getReferencia().trim() : ref);
                        mov.setMbacontrapar((m.getContraparte() != null && !m.getContraparte().isBlank()) ? m.getContraparte().trim() : c.getCompprvrazon());
                        mov.setMbacontraruc(c.getCompprvruc());
                        mov.setMbausucrea(c.getCompusucrea());
                        mov.setMbaorigid("FC");   // origen de negocio: Facturación Compra
                        mbaid = movimientoBancarioService.registrarInterno(conn, mov, "PAGO");
                        break;
                    }
                    case "CHEQUE": {
                        ChequePropio ch = new ChequePropio();
                        ch.setChpchqid(m.getChqid());
                        ch.setChpcbaid(m.getCbaid());
                        ch.setChpdiferido(m.isDiferido());
                        ch.setChpfecemi(m.getFecemi());
                        ch.setChpfecpago(m.getFecpago());
                        ch.setChpimporte(imp);
                        ch.setChpbenefic(c.getCompprvrazon());
                        ch.setChpbeneruc(c.getCompprvruc());
                        ch.setChpconcepto(concepto);
                        ch.setChpusucrea(c.getCompusucrea());
                        ch.setChporigid("FC");   // origen de negocio: Facturación Compra
                        chpid = chequePropioService.emitirInterno(conn, ch);
                        break;
                    }
                    default:
                        throw new SQLException("Forma de pago inválida: " + m.getCmforma());
                }
                st.setLong(1, c.getCompraid());
                st.setString(2, m.getCmforma());
                st.setDouble(3, m.getCmimporte());
                st.setObject(4, mbaid);
                st.setObject(5, chpid);
                st.setObject(6, efid);
                st.addBatch();
            }
            st.executeBatch();
        }
    }

    /** Revierte los instrumentos del pago de contado al anular la compra (borra compra_medio primero). */
    private void revertirMediosContado(Connection conn, long compraid) throws SQLException {
        List<Long> mbaids = new ArrayList<>(), chpids = new ArrayList<>(), efids = new ArrayList<>();
        try (PreparedStatement st = conn.prepareStatement(
                "SELECT cmmbaid, cmchpid, cmefid FROM public.compra_medio WHERE cmcompraid = ?")) {
            st.setLong(1, compraid);
            try (ResultSet rs = st.executeQuery()) {
                while (rs.next()) {
                    Long mbaid = (Long) rs.getObject("cmmbaid");
                    Long chpid = (Long) rs.getObject("cmchpid");
                    Long efid = (Long) rs.getObject("cmefid");
                    if (mbaid != null) mbaids.add(mbaid);
                    if (chpid != null) chpids.add(chpid);
                    if (efid != null) efids.add(efid);
                }
            }
        }
        try (PreparedStatement del = conn.prepareStatement("DELETE FROM public.compra_medio WHERE cmcompraid = ?")) {
            del.setLong(1, compraid);
            del.executeUpdate();
        }
        for (Long mbaid : mbaids) movimientoBancarioService.anularInterno(conn, mbaid, "Anulación de compra contado", null);
        for (Long chpid : chpids) chequePropioService.revertirDePago(conn, chpid, false);
        for (Long efid : efids) efectivoService.anularInterno(conn, efid);
    }

    private void actualizarCostos(Connection conn, Compra c) throws SQLException {
        Map<Long, BigDecimal> cantPorPro = new HashMap<>();
        Map<Long, BigDecimal> costoPorPro = new HashMap<>();   // Σ (cantidad × costo) por producto
        for (CompraDetalle d : c.getDetalles()) {
            if (d.getCdcantidad() == null || d.getCdcosto() == null) continue;
            cantPorPro.merge(d.getCdproid(), d.getCdcantidad(), BigDecimal::add);
            costoPorPro.merge(d.getCdproid(), d.getCdcantidad().multiply(d.getCdcosto()), BigDecimal::add);
        }
        for (Map.Entry<Long, BigDecimal> e : cantPorPro.entrySet()) {
            BigDecimal cant = e.getValue();
            if (cant.signum() <= 0) continue;
            BigDecimal costoPonderado = costoPorPro.get(e.getKey()).divide(cant, 4, RoundingMode.HALF_UP);
            productoService.actualizarCostoPorCompra(conn, e.getKey(), cant, costoPonderado);
        }
    }

    // ---------------- stock ----------------
    private void moverStock(Connection conn, Compra c, String tipo) throws SQLException {
        for (CompraDetalle d : c.getDetalles()) {
            if (!controlaStock(conn, d.getCdproid())) continue;   // servicios / no controlados: sin movimiento
            MovimientoStock mov = new MovimientoStock();
            mov.setId_producto(d.getCdproid());
            mov.setId_deposito(d.getCddepid());
            mov.setTipo_movimiento(tipo);
            mov.setCantidad(d.getCdcantidad().doubleValue());
            mov.setId_referencia(String.valueOf(c.getCompraid()));
            mov.setDocumento_referencia("Compra Nº " + c.getCompnumero() + "/" + c.getCompejercicio());
            mov.setCosto_unitario(d.getCdcosto());   // valoriza el movimiento con el costo real de la línea
            movimientoStockService.insert(mov, ORIGEN_COMPRA, conn);
        }
    }

    private boolean controlaStock(Connection conn, long proid) throws SQLException {
        try (PreparedStatement stmt = conn.prepareStatement("SELECT ctrlstock FROM public.producto WHERE proid = ?")) {
            stmt.setLong(1, proid);
            try (ResultSet rs = stmt.executeQuery()) { return rs.next() && rs.getBoolean("ctrlstock"); }
        }
    }

    // ---------------- IVA / totales ----------------
    private void calcularTotales(Compra c) {
        int escala = "PYG".equals(c.getCompmoneda()) ? 0 : 4;   // guaraníes sin decimales
        BigDecimal grav10 = BigDecimal.ZERO, iva10 = BigDecimal.ZERO, grav5 = BigDecimal.ZERO, iva5 = BigDecimal.ZERO, exenta = BigDecimal.ZERO, total = BigDecimal.ZERO;
        int orden = 1;
        for (CompraDetalle d : c.getDetalles()) {
            BigDecimal subtotal = d.getCdcantidad().multiply(d.getCdcosto()).setScale(escala, RoundingMode.HALF_UP);
            d.setCdsubtotal(subtotal);
            d.setCdorden(orden++);
            BigDecimal base = BigDecimal.ZERO, iva = BigDecimal.ZERO;
            if (d.getCdafectiva() == 2 || d.getCdafectiva() == 3) {          // exonerado / exento
                exenta = exenta.add(subtotal);
            } else {
                BigDecimal prop = (d.getCdafectiva() == 4 && d.getCdpropiva() != null) ? d.getCdpropiva() : BigDecimal.valueOf(100);
                BigDecimal gravConIva = subtotal.multiply(prop).divide(BigDecimal.valueOf(100), 6, RoundingMode.HALF_UP);
                BigDecimal factor = BigDecimal.ONE.add(BigDecimal.valueOf(d.getCdtasaiva()).divide(BigDecimal.valueOf(100), 6, RoundingMode.HALF_UP));
                base = gravConIva.divide(factor, escala, RoundingMode.HALF_UP);
                iva = gravConIva.setScale(escala, RoundingMode.HALF_UP).subtract(base);
                if (d.getCdafectiva() == 4) exenta = exenta.add(subtotal.subtract(gravConIva.setScale(escala, RoundingMode.HALF_UP)));
                if (d.getCdtasaiva() == 10) { grav10 = grav10.add(base); iva10 = iva10.add(iva); }
                else if (d.getCdtasaiva() == 5) { grav5 = grav5.add(base); iva5 = iva5.add(iva); }
            }
            d.setCdbaseimp(base);
            d.setCdmontoiva(iva);
            total = total.add(subtotal);
        }
        c.setCompgrav10(grav10); c.setCompiva10(iva10); c.setCompgrav5(grav5); c.setCompiva5(iva5);
        c.setCompexenta(exenta); c.setComptotal(total);
    }

    // ---------------- helpers ----------------
    private String validar(Compra c) {
        // El proveedor es válido si viene con id, o con RUC + razón (se resuelve/crea al guardar).
        boolean sinProveedor = c.getCompprvid() <= 0
                && (c.getCompprvruc() == null || c.getCompprvruc().isBlank()
                    || c.getCompprvrazon() == null || c.getCompprvrazon().isBlank());
        if (sinProveedor || c.getCompfecha() == null || c.getCompmoneda() == null || c.getCompmoneda().isBlank() || c.getCompdepid() <= 0)
            return "Proveedor, fecha, moneda y depósito son obligatorios.";
        if (c.getDetalles() == null || c.getDetalles().isEmpty())
            return "La compra debe tener al menos un ítem.";
        for (CompraDetalle d : c.getDetalles()) {
            if (d.getCdproid() <= 0 || d.getCddepid() <= 0 || d.getCdcantidad() == null || d.getCdcantidad().signum() <= 0 || d.getCdcosto() == null || d.getCdcosto().signum() < 0)
                return "Cada ítem necesita producto, depósito, cantidad (>0) y costo (>=0).";
        }
        return null;
    }

    private BigDecimal tc(Compra c) {
        if ("PYG".equals(c.getCompmoneda())) return BigDecimal.ONE;
        return (c.getComptipcambio() != null && c.getComptipcambio().signum() > 0) ? c.getComptipcambio() : BigDecimal.ONE;
    }

    // Si la compra no trae un proveedor de la base (compprvid <= 0), lo resuelve/crea por RUC
    // (delegando en ProveedorImpl, dueño de la tabla) dentro de esta misma transacción.
    private void resolverProveedor(Connection conn, Compra c) throws SQLException {
        if (c.getCompprvid() > 0) return;
        long id = proveedorService.resolverProveedorId(conn, c.getCompprvruc(), c.getCompprvrazon());
        c.setCompprvid(id);
    }

    private void completarSnapshotProveedor(Connection conn, Compra c) throws SQLException {
        if (c.getCompprvrazon() != null && !c.getCompprvrazon().isBlank()) return;
        try (PreparedStatement stmt = conn.prepareStatement("SELECT prvrazon, prvruc FROM public.proveedor WHERE prvid = ?")) {
            stmt.setLong(1, c.getCompprvid());
            try (ResultSet rs = stmt.executeQuery()) {
                if (rs.next()) { c.setCompprvrazon(rs.getString("prvrazon")); if (c.getCompprvruc() == null) c.setCompprvruc(rs.getString("prvruc")); }
                else throw new SQLException("Proveedor inexistente.");
            }
        }
    }

    private void insertarDetalle(Connection conn, long compraid, Compra c) throws SQLException {
        try (PreparedStatement stmt = conn.prepareStatement("INSERT INTO public.compra_detalle(" +
                "cdcompraid, cdorden, cdproid, cddescri, cddepid, cdcantidad, cdcosto, cdafectiva, cdtasaiva, cdpropiva, cdbaseimp, cdmontoiva, cdsubtotal) " +
                "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?);")) {
            for (CompraDetalle d : c.getDetalles()) {
                int i = 1;
                stmt.setLong(i++, compraid);
                stmt.setInt(i++, d.getCdorden());
                stmt.setLong(i++, d.getCdproid());
                stmt.setString(i++, d.getCddescri() != null ? d.getCddescri() : "");
                stmt.setLong(i++, d.getCddepid());
                stmt.setBigDecimal(i++, d.getCdcantidad());
                stmt.setBigDecimal(i++, d.getCdcosto());
                stmt.setInt(i++, d.getCdafectiva());
                stmt.setInt(i++, d.getCdtasaiva());
                stmt.setBigDecimal(i++, d.getCdpropiva() != null ? d.getCdpropiva() : BigDecimal.valueOf(d.getCdafectiva() == 2 || d.getCdafectiva() == 3 ? 0 : 100));
                stmt.setBigDecimal(i++, d.getCdbaseimp());
                stmt.setBigDecimal(i++, d.getCdmontoiva());
                stmt.setBigDecimal(i, d.getCdsubtotal());
                stmt.addBatch();
            }
            stmt.executeBatch();
        }
    }

    private Compra cargar(Connection conn, long id) throws SQLException {
        Compra c;
        try (PreparedStatement stmt = conn.prepareStatement(SELECT_BASE + "WHERE c.compraid = ?")) {
            stmt.setLong(1, id);
            try (ResultSet rs = stmt.executeQuery()) { if (!rs.next()) return null; c = mapRow(rs); }
        }
        c.setDetalles(new ArrayList<>());
        try (PreparedStatement stmt = conn.prepareStatement(
                "SELECT cd.*, d.depnom AS depnombre FROM public.compra_detalle cd LEFT JOIN public.deposito d ON d.depid = cd.cddepid WHERE cd.cdcompraid = ? ORDER BY cd.cdorden")) {
            stmt.setLong(1, id);
            try (ResultSet rs = stmt.executeQuery()) { while (rs.next()) c.getDetalles().add(mapDet(rs)); }
        }
        c.setCuotas(new ArrayList<>());
        try (PreparedStatement stmt = conn.prepareStatement(
                "SELECT * FROM public.compra_cuota WHERE ccucompraid = ? ORDER BY ccunumero")) {
            stmt.setLong(1, id);
            try (ResultSet rs = stmt.executeQuery()) { while (rs.next()) c.getCuotas().add(mapCuota(rs)); }
        }
        return c;
    }

    // Genera las cuotas de una compra a crédito (espejo de DocumentoImpl.generarCuotasCredito para ventas).
    // La entrega inicial se guarda como cuota 0; el resto (comptotal - entrega) se financia en N cuotas mensuales.
    private void generarCuotasCredito(Connection conn, Compra c) throws SQLException {
        boolean credito = "CREDITO".equalsIgnoreCase(c.getCompcondicion());
        int n = c.getCompcuotas();
        if (!credito || n <= 0) return;

        boolean pyg = c.getCompmoneda() == null || "PYG".equalsIgnoreCase(c.getCompmoneda());
        double total = c.getComptotal() != null ? c.getComptotal().doubleValue() : 0;
        double entrega = c.getCompentrega();
        if (pyg) entrega = Math.round(entrega);
        double saldo = total - entrega;
        if (saldo < 0) saldo = 0;

        LocalDate base = (c.getCompfecha() != null ? c.getCompfecha() : LocalDate.now());
        double cuotaBase = pyg ? Math.round(saldo / n) : Math.round((saldo / n) * 100.0) / 100.0;

        String nroComp = nroComprobante(c);
        java.sql.Date fecCompra = Date.valueOf(base);

        try (PreparedStatement stmt = conn.prepareStatement("INSERT INTO public.compra_cuota(" +
                "ccucompraid, ccunumero, ccucantcuotas, ccufecvto, ccumonto, ccusaldo, " +
                "ccunrocomp, ccufeccompra, ccumoneda, ccuestab, ccuprvid, ccuprvrazon, ccutipdoc) " +
                "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)")) {
            if (entrega > 0) {
                bindCuota(stmt, c, 0, n, Date.valueOf(base), entrega, nroComp, fecCompra);
                stmt.addBatch();
            }
            double acumulado = 0;
            for (int i = 1; i <= n; i++) {
                double monto = (i < n) ? cuotaBase : Math.round((saldo - acumulado) * 100.0) / 100.0;
                if (pyg) monto = Math.round(monto);
                acumulado += monto;
                bindCuota(stmt, c, i, n, Date.valueOf(base.plusMonths(i)), monto, nroComp, fecCompra);
                stmt.addBatch();
            }
            stmt.executeBatch();
        }
    }

    private void bindCuota(PreparedStatement stmt, Compra c, int numero, int cant, java.sql.Date fecvto,
                           double monto, String nroComp, java.sql.Date fecCompra) throws SQLException {
        int i = 1;
        stmt.setLong(i++, c.getCompraid());
        stmt.setInt(i++, numero);
        stmt.setInt(i++, cant);
        stmt.setDate(i++, fecvto);
        stmt.setBigDecimal(i++, BigDecimal.valueOf(monto));
        stmt.setBigDecimal(i++, BigDecimal.valueOf(monto));   // ccusaldo arranca = ccumonto
        stmt.setString(i++, nroComp);
        stmt.setDate(i++, fecCompra);
        stmt.setString(i++, c.getCompmoneda());
        stmt.setString(i++, blankToNull(c.getCompestab()));
        stmt.setLong(i++, c.getCompprvid());
        stmt.setString(i++, c.getCompprvrazon());
        stmt.setString(i, c.getComptipdoc());
    }

    // Nº completo del comprobante del proveedor: estab-punexp-numero (o solo el número si faltan partes).
    private String nroComprobante(Compra c) {
        if (c.getCompnrocomp() == null) return null;
        if (c.getCompestab() != null && c.getComppunexp() != null)
            return String.format("%s-%s-%07d", c.getCompestab(), c.getComppunexp(), c.getCompnrocomp());
        return String.valueOf(c.getCompnrocomp());
    }

    @Override
    public ResponseEntity<DefaultResponse<CuotaCompraPendienteDto>> cuotasPendientes(long prvid) {
        String sql = "SELECT ccuid, ccucompraid, ccunumero, ccucantcuotas, ccufecvto, ccumonto, ccusaldo, " +
                "       ccuestab AS estab, ccutipdoc AS tipodoc, ccunrocomp AS nrocomp, ccumoneda AS moneda " +
                "FROM public.compra_cuota " +
                "WHERE ccuprvid = ? AND ccusaldo > 0 AND ccuestado = 'PENDIENTE' " +
                "ORDER BY ccufecvto, ccucompraid, ccunumero";
        List<CuotaCompraPendienteDto> lista = new ArrayList<>();
        try (Connection conn = dsManager.getDataSource();
             PreparedStatement st = conn.prepareStatement(sql)) {
            st.setLong(1, prvid);
            try (ResultSet rs = st.executeQuery()) {
                while (rs.next()) {
                    CuotaCompraPendienteDto d = new CuotaCompraPendienteDto();
                    d.setCcuid(rs.getLong("ccuid"));
                    d.setCcucompraid(rs.getLong("ccucompraid"));
                    d.setCcunumero(rs.getInt("ccunumero"));
                    d.setCcucantcuotas(rs.getInt("ccucantcuotas"));
                    Date f = rs.getDate("ccufecvto");
                    d.setCcufecvto(f != null ? f.toLocalDate() : null);
                    d.setCcumonto(rs.getDouble("ccumonto"));
                    d.setCcusaldo(rs.getDouble("ccusaldo"));
                    d.setCcuestab(rs.getString("estab"));
                    d.setTipodoc(rs.getString("tipodoc"));
                    d.setNrocomp(rs.getString("nrocomp"));
                    d.setCcumoneda(rs.getString("moneda"));
                    lista.add(d);
                }
            }
            return ResponseBuilder.ok(lista, lista.size());
        } catch (SQLException e) {
            log.error("SQLException cuotasPendientes compra: ", e);
            throw new RuntimeException(e);
        }
    }

    @Override
    public void aplicarPago(Connection conn, long ccuid, double importe) throws SQLException {
        double saldo;
        try (PreparedStatement st = conn.prepareStatement(
                "SELECT ccusaldo FROM public.compra_cuota WHERE ccuid = ? FOR UPDATE")) {
            st.setLong(1, ccuid);
            try (ResultSet rs = st.executeQuery()) {
                if (!rs.next()) throw new SQLException("Cuota de compra " + ccuid + " inexistente.");
                saldo = rs.getDouble("ccusaldo");
            }
        }
        double nuevoSaldo = Math.round((saldo - importe) * 100.0) / 100.0;
        if (nuevoSaldo < -0.009) throw new SQLException("El importe supera el saldo de la cuota " + ccuid + ".");
        if (nuevoSaldo < 0) nuevoSaldo = 0;
        String estado = nuevoSaldo <= 0.009 ? "PAGADA" : "PENDIENTE";
        try (PreparedStatement st = conn.prepareStatement(
                "UPDATE public.compra_cuota SET ccusaldo = ?, ccuestado = ? WHERE ccuid = ?")) {
            st.setDouble(1, nuevoSaldo);
            st.setString(2, estado);
            st.setLong(3, ccuid);
            st.executeUpdate();
        }
    }

    @Override
    public void revertirPago(Connection conn, long ccuid, double importe) throws SQLException {
        try (PreparedStatement st = conn.prepareStatement(
                "UPDATE public.compra_cuota SET ccusaldo = ccusaldo + ?, ccuestado = 'PENDIENTE' WHERE ccuid = ?")) {
            st.setDouble(1, importe);
            st.setLong(2, ccuid);
            st.executeUpdate();
        }
    }

    private CompraCuota mapCuota(ResultSet rs) throws SQLException {
        CompraCuota q = new CompraCuota();
        q.setCcuid(rs.getLong("ccuid"));
        q.setCcucompraid(rs.getLong("ccucompraid"));
        q.setCcunumero(rs.getInt("ccunumero"));
        q.setCcucantcuotas(rs.getInt("ccucantcuotas"));
        q.setCcufecvto(toLocal(rs.getDate("ccufecvto")));
        q.setCcumonto(rs.getDouble("ccumonto"));
        q.setCcusaldo(rs.getDouble("ccusaldo"));
        q.setCcuestado(rs.getString("ccuestado"));
        q.setCcunrocomp(rs.getString("ccunrocomp"));
        q.setCcufeccompra(toLocal(rs.getDate("ccufeccompra")));
        q.setCcumoneda(rs.getString("ccumoneda"));
        q.setCcuestab(rs.getString("ccuestab"));
        q.setCcuprvid((Long) rs.getObject("ccuprvid"));
        q.setCcuprvrazon(rs.getString("ccuprvrazon"));
        q.setCcutipdoc(rs.getString("ccutipdoc"));
        return q;
    }

    private static String blankToNull(String s) { return (s == null || s.isBlank()) ? null : s; }
    private static LocalDate toLocal(Date d) { return d != null ? d.toLocalDate() : null; }

    private Compra mapRow(ResultSet rs) throws SQLException {
        Compra c = new Compra();
        c.setCompraid(rs.getLong("compraid"));
        c.setCompnumero(rs.getInt("compnumero"));
        c.setCompejercicio(rs.getInt("compejercicio"));
        c.setCompfecha(toLocal(rs.getDate("compfecha")));
        c.setCompprvid(rs.getLong("compprvid"));
        c.setCompprvrazon(rs.getString("compprvrazon"));
        c.setCompprvruc(rs.getString("compprvruc"));
        c.setComptipdoc(rs.getString("comptipdoc"));
        c.setComptimbrado(rs.getString("comptimbrado"));
        c.setCompestab(rs.getString("compestab"));
        c.setComppunexp(rs.getString("comppunexp"));
        c.setCompnrocomp((Integer) rs.getObject("compnrocomp"));
        c.setCompfecvto(toLocal(rs.getDate("compfecvto")));
        c.setCompelectronica(rs.getBoolean("compelectronica"));
        c.setCompcondicion(rs.getString("compcondicion"));
        c.setCompcuotas(rs.getInt("compcuotas"));
        c.setCompentrega(rs.getDouble("compentrega"));
        c.setCompmoneda(rs.getString("compmoneda"));
        c.setComptipcambio(rs.getBigDecimal("comptipcambio"));
        c.setCompdepid(rs.getLong("compdepid"));
        c.setCompgrav10(rs.getBigDecimal("compgrav10"));
        c.setCompiva10(rs.getBigDecimal("compiva10"));
        c.setCompgrav5(rs.getBigDecimal("compgrav5"));
        c.setCompiva5(rs.getBigDecimal("compiva5"));
        c.setCompexenta(rs.getBigDecimal("compexenta"));
        c.setComptotal(rs.getBigDecimal("comptotal"));
        c.setCompestado(rs.getString("compestado"));
        c.setCompobserva(rs.getString("compobserva"));
        c.setCompmotanul(rs.getString("compmotanul"));
        Timestamp fa = rs.getTimestamp("compfecanul"); c.setCompfecanul(fa != null ? fa.toLocalDateTime() : null);
        c.setCompusuanul((Integer) rs.getObject("compusuanul"));
        Timestamp cr = rs.getTimestamp("compcreated"); c.setCompcreated(cr != null ? cr.toLocalDateTime() : null);
        c.setCompusucrea((Integer) rs.getObject("compusucrea"));
        c.setDepnombre(rs.getString("depnombre"));
        return c;
    }

    private CompraDetalle mapDet(ResultSet rs) throws SQLException {
        CompraDetalle d = new CompraDetalle();
        d.setCdid(rs.getLong("cdid"));
        d.setCdcompraid(rs.getLong("cdcompraid"));
        d.setCdorden(rs.getInt("cdorden"));
        d.setCdproid(rs.getLong("cdproid"));
        d.setCddescri(rs.getString("cddescri"));
        d.setCddepid(rs.getLong("cddepid"));
        d.setCdcantidad(rs.getBigDecimal("cdcantidad"));
        d.setCdcosto(rs.getBigDecimal("cdcosto"));
        d.setCdafectiva(rs.getInt("cdafectiva"));
        d.setCdtasaiva(rs.getInt("cdtasaiva"));
        d.setCdpropiva(rs.getBigDecimal("cdpropiva"));
        d.setCdbaseimp(rs.getBigDecimal("cdbaseimp"));
        d.setCdmontoiva(rs.getBigDecimal("cdmontoiva"));
        d.setCdsubtotal(rs.getBigDecimal("cdsubtotal"));
        d.setDepnombre(rs.getString("depnombre"));
        return d;
    }

    private void rollback(Connection conn) { if (conn != null) try { conn.rollback(); } catch (SQLException ex) { log.error("rollback: ", ex); } }
    private void close(Connection conn) { if (conn != null) try { conn.setAutoCommit(true); conn.close(); } catch (SQLException ex) { log.error("close: ", ex); } }
}
