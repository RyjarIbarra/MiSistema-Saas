package com.MiSistema.Implementacion;

import com.MiSistema.Connection.DataSourceManager;
import com.MiSistema.GlobalExceptionHandler.ResponseBuilder;
import com.MiSistema.Modelos.ChequePropio;
import com.MiSistema.Modelos.Efectivo;
import com.MiSistema.Modelos.MovimientoBancario;
import com.MiSistema.Modelos.Pago;
import com.MiSistema.Modelos.PagoDetalle;
import com.MiSistema.Modelos.PagoMedio;
import com.MiSistema.ModelsDto.Banco.ChequeFiltro;
import com.MiSistema.ModelsDto.DefaultResponse;
import com.MiSistema.Services.ChequePropioService;
import com.MiSistema.Services.CompraService;
import com.MiSistema.Services.EfectivoService;
import com.MiSistema.Services.MovimientoBancarioService;
import com.MiSistema.Services.PagoService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.sql.*;
import java.util.ArrayList;
import java.util.List;

@Service
@RequiredArgsConstructor
@Slf4j
public class PagoImpl implements PagoService {

    private final DataSourceManager dsManager;
    // El pago de cuotas (tabla compra_cuota) vive en CompraImpl; se usa por inyección.
    private final CompraService compraService;
    // Instrumentos del pago (Bancos + efectivo), creados en la misma transacción por inyección.
    private final MovimientoBancarioService movimientoBancarioService;
    private final ChequePropioService chequePropioService;
    private final EfectivoService efectivoService;

    @Override
    public ResponseEntity<DefaultResponse<Pago>> list(ChequeFiltro filtro) {
        List<Pago> lista = new ArrayList<>();
        long total;
        String texto = filtro.getTexto() != null ? filtro.getTexto() : "";
        String estado = filtro.getEstado() != null ? filtro.getEstado() : "";
        String where = "WHERE (COALESCE(pagnropago,'') ILIKE ? OR pagprvrazon ILIKE ? OR pagprvruc ILIKE ?) " +
                "AND (? = '' OR pagestado = ?) ";
        String sql = "SELECT p.*, (SELECT string_agg(DISTINCT pm.pmforma, ',' ORDER BY pm.pmforma) " +
                "FROM public.pago_medio pm WHERE pm.pmpagid = p.pagid) AS pagformasdet " +
                "FROM public.pago p " + where + "ORDER BY p.pagid DESC LIMIT ? OFFSET ?";
        String countSql = "SELECT count(*) AS total FROM public.pago " + where;
        try (Connection conn = dsManager.getDataSource();
             PreparedStatement st = conn.prepareStatement(sql);
             PreparedStatement stC = conn.prepareStatement(countSql)) {
            String like = "%" + texto + "%";
            st.setString(1, like); st.setString(2, like); st.setString(3, like);
            st.setString(4, estado); st.setString(5, estado);
            st.setLong(6, filtro.getLimit()); st.setLong(7, filtro.getOffset());
            stC.setString(1, like); stC.setString(2, like); stC.setString(3, like);
            stC.setString(4, estado); stC.setString(5, estado);
            try (ResultSet rs = stC.executeQuery()) { rs.next(); total = rs.getLong("total"); }
            try (ResultSet rs = st.executeQuery()) {
                while (rs.next()) {
                    Pago p = mapRow(rs);
                    p.setPagformasdet(rs.getString("pagformasdet"));
                    lista.add(p);
                }
            }
            return ResponseBuilder.ok(lista, total);
        } catch (SQLException e) {
            log.error("SQLException list pago: ", e);
            throw new RuntimeException(e);
        }
    }

    @Override
    public ResponseEntity<DefaultResponse<Pago>> getById(long id) {
        try (Connection conn = dsManager.getDataSource()) {
            Pago p = cargar(conn, id);
            if (p == null) return ResponseBuilder.error("Pago no encontrado.");
            return ResponseBuilder.ok(p);
        } catch (SQLException e) {
            log.error("SQLException getById pago: ", e);
            throw new RuntimeException(e);
        }
    }

    @Override
    public ResponseEntity<DefaultResponse<Pago>> crear(Pago p) {
        String error = validar(p);
        if (error != null) return ResponseBuilder.error(error);

        Connection conn = null;
        try {
            conn = dsManager.getDataSource();
            conn.setAutoCommit(false);

            double total = 0;
            for (PagoDetalle d : p.getDetalle()) total += d.getPdimporte();
            total = Math.round(total * 100.0) / 100.0;
            p.setPagtotal(total);

            String nroPago = (p.getPagnropago() != null && !p.getPagnropago().isBlank())
                    ? p.getPagnropago().trim()
                    : calcularSiguienteNumeroPago(conn);
            p.setPagnropago(nroPago);

            String errMedios = validarMedios(p, total);
            if (errMedios != null) { conn.rollback(); return ResponseBuilder.error(errMedios); }
            p.setPagformapago(formaPagoDe(p.getMedios()));

            long pagid;
            try (PreparedStatement st = conn.prepareStatement("INSERT INTO public.pago(" +
                    "pagfecha, pagnropago, pagsucursal, pagprvid, pagprvrazon, pagprvruc, pagmoneda, " +
                    "pagtotal, pagformapago, pagobserva, pagestado, pagusucrea) " +
                    "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 'EMITIDO', ?) RETURNING pagid")) {
                int i = 1;
                st.setDate(i++, Date.valueOf(p.getPagfecha()));
                st.setString(i++, p.getPagnropago());
                st.setString(i++, p.getPagsucursal());
                st.setLong(i++, p.getPagprvid());
                st.setString(i++, p.getPagprvrazon());
                st.setString(i++, p.getPagprvruc());
                st.setString(i++, p.getPagmoneda() != null ? p.getPagmoneda() : "PYG");
                st.setDouble(i++, p.getPagtotal());
                st.setString(i++, p.getPagformapago() != null ? p.getPagformapago() : "EFECTIVO");
                st.setString(i++, p.getPagobserva());
                st.setObject(i, p.getPagusucrea());
                try (ResultSet rs = st.executeQuery()) { rs.next(); pagid = rs.getLong("pagid"); }
            }
            p.setPagid(pagid);

            insertarDetalleYPagar(conn, pagid, p.getDetalle());
            crearMedios(conn, p);

            conn.commit();
            return ResponseBuilder.ok(cargar(conn, pagid));
        } catch (SQLException e) {
            rollback(conn);
            log.error("SQLException crear pago: ", e);
            return ResponseBuilder.error("No se pudo registrar el pago: " + e.getMessage());
        } finally {
            close(conn);
        }
    }

    @Override
    public ResponseEntity<DefaultResponse<Pago>> actualizar(Pago p) {
        String error = validar(p);
        if (error != null) return ResponseBuilder.error(error);

        Connection conn = null;
        try {
            conn = dsManager.getDataSource();
            conn.setAutoCommit(false);

            try (PreparedStatement st = conn.prepareStatement(
                    "SELECT pagestado FROM public.pago WHERE pagid = ? FOR UPDATE")) {
                st.setLong(1, p.getPagid());
                try (ResultSet rs = st.executeQuery()) {
                    if (!rs.next()) { conn.rollback(); return ResponseBuilder.error("Pago no encontrado."); }
                    if (!"EMITIDO".equals(rs.getString("pagestado"))) {
                        conn.rollback();
                        return ResponseBuilder.error("Solo se puede modificar un pago emitido.");
                    }
                }
            }

            revertirPagosDetalle(conn, p.getPagid());
            revertirMedios(conn, p.getPagid(), false);
            try (PreparedStatement del = conn.prepareStatement("DELETE FROM public.pago_detalle WHERE pdpagid = ?")) {
                del.setLong(1, p.getPagid());
                del.executeUpdate();
            }

            double total = 0;
            for (PagoDetalle d : p.getDetalle()) total += d.getPdimporte();
            total = Math.round(total * 100.0) / 100.0;
            p.setPagtotal(total);

            String errMedios = validarMedios(p, total);
            if (errMedios != null) { conn.rollback(); return ResponseBuilder.error(errMedios); }
            p.setPagformapago(formaPagoDe(p.getMedios()));

            try (PreparedStatement st = conn.prepareStatement("UPDATE public.pago SET " +
                    "pagfecha=?, pagnropago=?, pagsucursal=?, pagprvid=?, pagprvrazon=?, pagprvruc=?, pagmoneda=?, pagtotal=?, " +
                    "pagformapago=?, pagobserva=? WHERE pagid=?")) {
                int i = 1;
                st.setDate(i++, Date.valueOf(p.getPagfecha()));
                st.setString(i++, (p.getPagnropago() != null && !p.getPagnropago().isBlank()) ? p.getPagnropago().trim() : null);
                st.setString(i++, p.getPagsucursal());
                st.setLong(i++, p.getPagprvid());
                st.setString(i++, p.getPagprvrazon());
                st.setString(i++, p.getPagprvruc());
                st.setString(i++, p.getPagmoneda() != null ? p.getPagmoneda() : "PYG");
                st.setDouble(i++, p.getPagtotal());
                st.setString(i++, p.getPagformapago() != null ? p.getPagformapago() : "EFECTIVO");
                st.setString(i++, p.getPagobserva());
                st.setLong(i, p.getPagid());
                st.executeUpdate();
            }

            insertarDetalleYPagar(conn, p.getPagid(), p.getDetalle());
            crearMedios(conn, p);

            conn.commit();
            return ResponseBuilder.ok(cargar(conn, p.getPagid()));
        } catch (SQLException e) {
            rollback(conn);
            log.error("SQLException actualizar pago: ", e);
            return ResponseBuilder.error("No se pudo modificar el pago: " + e.getMessage());
        } finally {
            close(conn);
        }
    }

    @Override
    public ResponseEntity<DefaultResponse<String>> eliminar(long id) {
        Connection conn = null;
        try {
            conn = dsManager.getDataSource();
            conn.setAutoCommit(false);

            String estado;
            try (PreparedStatement st = conn.prepareStatement(
                    "SELECT pagestado FROM public.pago WHERE pagid = ? FOR UPDATE")) {
                st.setLong(1, id);
                try (ResultSet rs = st.executeQuery()) {
                    if (!rs.next()) { conn.rollback(); return ResponseBuilder.error("Pago no encontrado."); }
                    estado = rs.getString("pagestado");
                }
            }
            if ("EMITIDO".equals(estado)) { revertirPagosDetalle(conn, id); revertirMedios(conn, id, true); }

            try (PreparedStatement st = conn.prepareStatement("DELETE FROM public.pago WHERE pagid = ?")) {
                st.setLong(1, id);
                st.executeUpdate();
            }
            conn.commit();
            return ResponseBuilder.ok("Pago eliminado.");
        } catch (SQLException e) {
            rollback(conn);
            log.error("SQLException eliminar pago: ", e);
            throw new RuntimeException(e);
        } finally {
            close(conn);
        }
    }

    @Override
    public ResponseEntity<DefaultResponse<String>> anular(long id, String motivo, Integer usu) {
        Connection conn = null;
        try {
            conn = dsManager.getDataSource();
            conn.setAutoCommit(false);

            String estado;
            try (PreparedStatement st = conn.prepareStatement(
                    "SELECT pagestado FROM public.pago WHERE pagid = ? FOR UPDATE")) {
                st.setLong(1, id);
                try (ResultSet rs = st.executeQuery()) {
                    if (!rs.next()) { conn.rollback(); return ResponseBuilder.error("Pago no encontrado."); }
                    estado = rs.getString("pagestado");
                }
            }
            if ("ANULADO".equals(estado)) { conn.rollback(); return ResponseBuilder.error("El pago ya está anulado."); }

            revertirPagosDetalle(conn, id);
            revertirMedios(conn, id, false);

            try (PreparedStatement st = conn.prepareStatement("UPDATE public.pago SET " +
                    "pagestado='ANULADO', pagmotanul=?, pagfecanul=NOW(), pagusuanul=? WHERE pagid=?")) {
                st.setString(1, motivo);
                st.setObject(2, usu);
                st.setLong(3, id);
                st.executeUpdate();
            }
            conn.commit();
            return ResponseBuilder.ok("Pago anulado.");
        } catch (SQLException e) {
            rollback(conn);
            log.error("SQLException anular pago: ", e);
            throw new RuntimeException(e);
        } finally {
            close(conn);
        }
    }

    @Override
    public ResponseEntity<DefaultResponse<String>> siguienteNumero() {
        try (Connection conn = dsManager.getDataSource()) {
            return ResponseBuilder.ok(calcularSiguienteNumeroPago(conn));
        } catch (SQLException e) {
            log.error("SQLException siguienteNumero pago: ", e);
            throw new RuntimeException(e);
        }
    }

    private String calcularSiguienteNumeroPago(Connection conn) throws SQLException {
        String last = null;
        try (PreparedStatement st = conn.prepareStatement(
                "SELECT pagnropago FROM public.pago " +
                "WHERE pagnropago IS NOT NULL AND pagnropago <> '' ORDER BY pagid DESC LIMIT 1");
             ResultSet rs = st.executeQuery()) {
            if (rs.next()) last = rs.getString("pagnropago");
        }
        return ReciboImpl.siguienteDe(last);
    }

    // ---------- Helpers ----------
    private void insertarDetalleYPagar(Connection conn, long pagid, List<PagoDetalle> detalle) throws SQLException {
        try (PreparedStatement st = conn.prepareStatement("INSERT INTO public.pago_detalle(" +
                "pdpagid, pdcuoid, pdcompraid, pdnrocomp, pdnrocuota, pdvencimiento, pdimporte) " +
                "VALUES (?, ?, ?, ?, ?, ?, ?)")) {
            for (PagoDetalle d : detalle) {
                st.setLong(1, pagid);
                st.setLong(2, d.getPdcuoid());
                st.setObject(3, d.getPdcompraid());
                st.setString(4, d.getPdnrocomp());
                st.setObject(5, d.getPdnrocuota());
                st.setDate(6, d.getPdvencimiento() != null ? Date.valueOf(d.getPdvencimiento()) : null);
                st.setDouble(7, d.getPdimporte());
                st.addBatch();
                compraService.aplicarPago(conn, d.getPdcuoid(), d.getPdimporte());
            }
            st.executeBatch();
        }
    }

    private void revertirPagosDetalle(Connection conn, long pagid) throws SQLException {
        try (PreparedStatement st = conn.prepareStatement(
                "SELECT pdcuoid, pdimporte FROM public.pago_detalle WHERE pdpagid = ?")) {
            st.setLong(1, pagid);
            try (ResultSet rs = st.executeQuery()) {
                while (rs.next()) {
                    compraService.revertirPago(conn, rs.getLong("pdcuoid"), rs.getDouble("pdimporte"));
                }
            }
        }
    }

    // ---------- Medios de pago (efectivo egreso / transferencia egreso / cheque propio) ----------

    private String validarMedios(Pago p, double total) {
        if (p.getMedios() == null || p.getMedios().isEmpty()) return "Indicá el detalle de pago (al menos una forma de pago).";
        double suma = 0;
        for (PagoMedio m : p.getMedios()) {
            if (m.getPmimporte() <= 0) return "El importe de cada forma de pago debe ser mayor a cero.";
            String f = m.getPmforma();
            if (f == null) return "Falta la forma de pago de un medio.";
            if ("TRANSFERENCIA".equals(f) && (m.getCbaid() == null || m.getCbaid() <= 0)) return "Elegí la cuenta bancaria de la transferencia.";
            if ("CHEQUE".equals(f) && (m.getChqid() == null || m.getChqid() <= 0 || m.getCbaid() == null || m.getCbaid() <= 0 || m.getFecemi() == null)) {
                return "Completá los datos del cheque (chequera, cuenta y fecha de emisión).";
            }
            suma += m.getPmimporte();
        }
        suma = Math.round(suma * 100.0) / 100.0;
        if (Math.abs(suma - total) > 0.01) {
            return "El total de las formas de pago no coincide con el total del pago.";
        }
        return null;
    }

    private String formaPagoDe(List<PagoMedio> medios) {
        String forma = null;
        for (PagoMedio m : medios) {
            if (forma == null) forma = m.getPmforma();
            else if (!forma.equals(m.getPmforma())) return "MIXTO";
        }
        return forma != null ? forma : "EFECTIVO";
    }

    // Crea el instrumento de cada medio (efectivo egreso / movimiento egreso / cheque propio) y la fila de pago_medio.
    private void crearMedios(Connection conn, Pago p) throws SQLException {
        if (p.getMedios() == null) return;
        String moneda = p.getPagmoneda() != null ? p.getPagmoneda() : "PYG";
        try (PreparedStatement st = conn.prepareStatement("INSERT INTO public.pago_medio(" +
                "pmpagid, pmforma, pmimporte, pmmbaid, pmchpid, pmefid) VALUES (?, ?, ?, ?, ?, ?)")) {
            for (PagoMedio m : p.getMedios()) {
                Long mbaid = null, chpid = null, efid = null;
                BigDecimal imp = BigDecimal.valueOf(m.getPmimporte());
                String concepto = (m.getConcepto() != null && !m.getConcepto().isBlank())
                        ? m.getConcepto()
                        : ("Pago " + (p.getPagnropago() != null ? p.getPagnropago() : "")
                           + (p.getPagprvrazon() != null ? " - " + p.getPagprvrazon() : ""));
                switch (m.getPmforma()) {
                    case "EFECTIVO": {
                        Efectivo e = new Efectivo();
                        e.setEforigen("PAGO");
                        e.setEfidref(p.getPagid());
                        e.setEftipo("EGRESO");
                        e.setEffecha(p.getPagfecha());
                        e.setEfmonto(m.getPmimporte());
                        e.setEfmoneda(moneda);
                        e.setEfconcepto(concepto);
                        e.setEfusucrea(p.getPagusucrea());
                        efid = efectivoService.registrarInterno(conn, e);
                        break;
                    }
                    case "TRANSFERENCIA": {
                        MovimientoBancario mov = new MovimientoBancario();
                        mov.setMbacbaid(m.getCbaid());
                        mov.setMbatipo("TRE");
                        mov.setMbafecha(p.getPagfecha());
                        mov.setMbaimporte(imp);
                        mov.setMbaconcepto(concepto);
                        mov.setMbarefext((m.getReferencia() != null && !m.getReferencia().isBlank())
                                ? m.getReferencia().trim()
                                : (p.getPagnropago() != null ? p.getPagnropago() : ""));
                        mov.setMbacontrapar((m.getContraparte() != null && !m.getContraparte().isBlank())
                                ? m.getContraparte().trim() : p.getPagprvrazon());
                        mov.setMbacontraruc(p.getPagprvruc());
                        mov.setMbausucrea(p.getPagusucrea());
                        mov.setMbaorigid("PA");   // origen de negocio: Pagos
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
                        ch.setChpbenefic(p.getPagprvrazon());
                        ch.setChpbeneruc(p.getPagprvruc());
                        ch.setChpconcepto(concepto);
                        ch.setChpusucrea(p.getPagusucrea());
                        ch.setChporigid("PA");   // origen de negocio: Pagos
                        chpid = chequePropioService.emitirInterno(conn, ch);
                        break;
                    }
                    default:
                        throw new SQLException("Forma de pago inválida: " + m.getPmforma());
                }
                st.setLong(1, p.getPagid());
                st.setString(2, m.getPmforma());
                st.setDouble(3, m.getPmimporte());
                st.setObject(4, mbaid);
                st.setObject(5, chpid);
                st.setObject(6, efid);
                st.addBatch();
            }
            st.executeBatch();
        }
    }

    // Revierte los instrumentos de los medios de un pago. eliminando=true borra físicamente el movimiento,
    // el cheque propio y el efectivo; false los deja ANULADO. Borra primero pago_medio para liberar sus FK.
    private void revertirMedios(Connection conn, long pagid, boolean eliminando) throws SQLException {
        List<Long> mbaids = new ArrayList<>(), chpids = new ArrayList<>(), efids = new ArrayList<>();
        try (PreparedStatement st = conn.prepareStatement(
                "SELECT pmmbaid, pmchpid, pmefid FROM public.pago_medio WHERE pmpagid = ?")) {
            st.setLong(1, pagid);
            try (ResultSet rs = st.executeQuery()) {
                while (rs.next()) {
                    Long mbaid = (Long) rs.getObject("pmmbaid");
                    Long chpid = (Long) rs.getObject("pmchpid");
                    Long efid = (Long) rs.getObject("pmefid");
                    if (mbaid != null) mbaids.add(mbaid);
                    if (chpid != null) chpids.add(chpid);
                    if (efid != null) efids.add(efid);
                }
            }
        }
        try (PreparedStatement del = conn.prepareStatement("DELETE FROM public.pago_medio WHERE pmpagid = ?")) {
            del.setLong(1, pagid);
            del.executeUpdate();
        }
        for (Long mbaid : mbaids) {
            if (eliminando) movimientoBancarioService.eliminarInterno(conn, mbaid);
            else movimientoBancarioService.anularInterno(conn, mbaid, "Anulación de pago", null);
        }
        for (Long chpid : chpids) chequePropioService.revertirDePago(conn, chpid, eliminando);
        for (Long efid : efids) {
            if (eliminando) efectivoService.eliminarInterno(conn, efid);
            else efectivoService.anularInterno(conn, efid);
        }
    }

    private List<PagoMedio> loadMedios(Connection conn, long pagid) throws SQLException {
        List<PagoMedio> lista = new ArrayList<>();
        try (PreparedStatement st = conn.prepareStatement(
                "SELECT * FROM public.pago_medio WHERE pmpagid = ? ORDER BY pmid")) {
            st.setLong(1, pagid);
            try (ResultSet rs = st.executeQuery()) {
                while (rs.next()) {
                    PagoMedio m = new PagoMedio();
                    m.setPmid(rs.getLong("pmid"));
                    m.setPmpagid(rs.getLong("pmpagid"));
                    m.setPmforma(rs.getString("pmforma"));
                    m.setPmimporte(rs.getDouble("pmimporte"));
                    m.setPmmbaid((Long) rs.getObject("pmmbaid"));
                    m.setPmchpid((Long) rs.getObject("pmchpid"));
                    m.setPmefid((Long) rs.getObject("pmefid"));
                    lista.add(m);
                }
            }
        }
        return lista;
    }

    private String validar(Pago p) {
        if (p.getPagfecha() == null) return "La fecha es obligatoria.";
        if (p.getPagprvid() <= 0) return "El proveedor es obligatorio.";
        if (p.getDetalle() == null || p.getDetalle().isEmpty()) return "Seleccioná al menos una cuota a pagar.";
        for (PagoDetalle d : p.getDetalle()) {
            if (d.getPdcuoid() <= 0) return "Cuota inválida en el detalle.";
            if (d.getPdimporte() <= 0) return "El importe de cada cuota debe ser mayor a cero.";
        }
        return null;
    }

    private Pago cargar(Connection conn, long id) throws SQLException {
        Pago p;
        try (PreparedStatement st = conn.prepareStatement("SELECT * FROM public.pago WHERE pagid = ?")) {
            st.setLong(1, id);
            try (ResultSet rs = st.executeQuery()) {
                if (!rs.next()) return null;
                p = mapRow(rs);
            }
        }
        List<PagoDetalle> det = new ArrayList<>();
        try (PreparedStatement st = conn.prepareStatement(
                "SELECT * FROM public.pago_detalle WHERE pdpagid = ? ORDER BY pdid")) {
            st.setLong(1, id);
            try (ResultSet rs = st.executeQuery()) {
                while (rs.next()) {
                    PagoDetalle d = new PagoDetalle();
                    d.setPdid(rs.getLong("pdid"));
                    d.setPdpagid(rs.getLong("pdpagid"));
                    d.setPdcuoid(rs.getLong("pdcuoid"));
                    d.setPdcompraid((Long) rs.getObject("pdcompraid"));
                    d.setPdnrocomp(rs.getString("pdnrocomp"));
                    d.setPdnrocuota((Integer) rs.getObject("pdnrocuota"));
                    Date v = rs.getDate("pdvencimiento");
                    d.setPdvencimiento(v != null ? v.toLocalDate() : null);
                    d.setPdimporte(rs.getDouble("pdimporte"));
                    det.add(d);
                }
            }
        }
        p.setDetalle(det);
        p.setMedios(loadMedios(conn, id));
        return p;
    }

    private Pago mapRow(ResultSet rs) throws SQLException {
        Pago p = new Pago();
        p.setPagid(rs.getLong("pagid"));
        Date f = rs.getDate("pagfecha");
        p.setPagfecha(f != null ? f.toLocalDate() : null);
        p.setPagnropago(rs.getString("pagnropago"));
        p.setPagsucursal(rs.getString("pagsucursal"));
        p.setPagprvid(rs.getLong("pagprvid"));
        p.setPagprvrazon(rs.getString("pagprvrazon"));
        p.setPagprvruc(rs.getString("pagprvruc"));
        p.setPagmoneda(rs.getString("pagmoneda"));
        p.setPagtotal(rs.getDouble("pagtotal"));
        p.setPagformapago(rs.getString("pagformapago"));
        p.setPagobserva(rs.getString("pagobserva"));
        p.setPagestado(rs.getString("pagestado"));
        p.setPagmotanul(rs.getString("pagmotanul"));
        Timestamp fa = rs.getTimestamp("pagfecanul");
        p.setPagfecanul(fa != null ? fa.toLocalDateTime() : null);
        p.setPagusuanul((Integer) rs.getObject("pagusuanul"));
        Timestamp cr = rs.getTimestamp("pagcreated");
        p.setPagcreated(cr != null ? cr.toLocalDateTime() : null);
        p.setPagusucrea((Integer) rs.getObject("pagusucrea"));
        return p;
    }

    private void rollback(Connection conn) {
        if (conn != null) try { conn.rollback(); } catch (SQLException ex) { log.error("rollback: ", ex); }
    }

    private void close(Connection conn) {
        if (conn != null) try { conn.close(); } catch (SQLException ex) { log.error("close: ", ex); }
    }
}
