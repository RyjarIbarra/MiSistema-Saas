package com.MiSistema.Implementacion;

import com.MiSistema.Connection.DataSourceManager;
import com.MiSistema.GlobalExceptionHandler.ResponseBuilder;
import com.MiSistema.Modelos.ChequeTercero;
import com.MiSistema.Modelos.Efectivo;
import com.MiSistema.Modelos.MovimientoBancario;
import com.MiSistema.Modelos.Recibo;
import com.MiSistema.Modelos.ReciboDetalle;
import com.MiSistema.Modelos.ReciboMedio;
import com.MiSistema.ModelsDto.Banco.ChequeFiltro;
import com.MiSistema.ModelsDto.DefaultResponse;
import com.MiSistema.Services.ChequeTerceroService;
import com.MiSistema.Services.DocumentoService;
import com.MiSistema.Services.EfectivoService;
import com.MiSistema.Services.MovimientoBancarioService;
import com.MiSistema.Services.ReciboService;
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
public class ReciboImpl implements ReciboService {

    private final DataSourceManager dsManager;
    // El cobro de cuotas (tabla documento_cuota) vive en DocumentoImpl; se usa por inyección.
    private final DocumentoService documentoService;
    // Instrumentos del cobro (Bancos + efectivo), creados en la misma transacción por inyección.
    private final MovimientoBancarioService movimientoBancarioService;
    private final ChequeTerceroService chequeTerceroService;
    private final EfectivoService efectivoService;

    @Override
    public ResponseEntity<DefaultResponse<Recibo>> list(ChequeFiltro filtro) {
        List<Recibo> lista = new ArrayList<>();
        long total;
        String texto = filtro.getTexto() != null ? filtro.getTexto() : "";
        String estado = filtro.getEstado() != null ? filtro.getEstado() : "";
        String where = "WHERE (COALESCE(recnrocobro,'') ILIKE ? OR reclirazon ILIKE ? OR recliruc ILIKE ?) " +
                "AND (? = '' OR recestado = ?) ";
        String sql = "SELECT r.*, (SELECT string_agg(DISTINCT rm.rmforma, ',' ORDER BY rm.rmforma) " +
                "FROM public.recibo_medio rm WHERE rm.rmrecid = r.recid) AS recformasdet " +
                "FROM public.recibo r " + where + "ORDER BY r.recid DESC LIMIT ? OFFSET ?";
        String countSql = "SELECT count(*) AS total FROM public.recibo " + where;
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
                    Recibo r = mapRow(rs);
                    r.setRecformasdet(rs.getString("recformasdet"));
                    lista.add(r);
                }
            }
            return ResponseBuilder.ok(lista, total);
        } catch (SQLException e) {
            log.error("SQLException list recibo: ", e);
            throw new RuntimeException(e);
        }
    }

    @Override
    public ResponseEntity<DefaultResponse<Recibo>> getById(long id) {
        try (Connection conn = dsManager.getDataSource()) {
            Recibo r = cargar(conn, id);
            if (r == null) return ResponseBuilder.error("Recibo no encontrado.");
            return ResponseBuilder.ok(r);
        } catch (SQLException e) {
            log.error("SQLException getById recibo: ", e);
            throw new RuntimeException(e);
        }
    }

    @Override
    public ResponseEntity<DefaultResponse<Recibo>> crear(Recibo r) {
        String error = validar(r);
        if (error != null) return ResponseBuilder.error(error);

        Connection conn = null;
        try {
            conn = dsManager.getDataSource();
            conn.setAutoCommit(false);

            double total = 0;
            for (ReciboDetalle d : r.getDetalle()) total += d.getRdimporte();
            total = Math.round(total * 100.0) / 100.0;
            r.setRectotal(total);

            // Nº de cobro visible: el que vino, o el autoincremental si vino vacío.
            String nroCobro = (r.getRecnrocobro() != null && !r.getRecnrocobro().isBlank())
                    ? r.getRecnrocobro().trim()
                    : calcularSiguienteNumeroCobro(conn);
            r.setRecnrocobro(nroCobro);

            // Forma de pago según los medios (una sola forma, o MIXTO), validando que sumen el total.
            String errMedios = validarMedios(r, total);
            if (errMedios != null) { conn.rollback(); return ResponseBuilder.error(errMedios); }
            r.setRecformapago(formaPagoDe(r.getMedios()));

            long recid;
            try (PreparedStatement st = conn.prepareStatement("INSERT INTO public.recibo(" +
                    "recfecha, recnrocobro, recsucursal, reccliid, reclirazon, recliruc, recmoneda, " +
                    "rectotal, recformapago, recobserva, recestado, recusucrea) " +
                    "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 'EMITIDO', ?) RETURNING recid")) {
                int i = 1;
                st.setDate(i++, Date.valueOf(r.getRecfecha()));
                st.setString(i++, r.getRecnrocobro());
                st.setString(i++, r.getRecsucursal());
                st.setLong(i++, r.getReccliid());
                st.setString(i++, r.getReclirazon());
                st.setString(i++, r.getRecliruc());
                st.setString(i++, r.getRecmoneda() != null ? r.getRecmoneda() : "PYG");
                st.setDouble(i++, r.getRectotal());
                st.setString(i++, r.getRecformapago() != null ? r.getRecformapago() : "EFECTIVO");
                st.setString(i++, r.getRecobserva());
                st.setObject(i, r.getRecusucrea());
                try (ResultSet rs = st.executeQuery()) { rs.next(); recid = rs.getLong("recid"); }
            }
            r.setRecid(recid);

            insertarDetalleYCobrar(conn, recid, r.getDetalle());
            crearMedios(conn, r);

            conn.commit();
            return ResponseBuilder.ok(cargar(conn, recid));
        } catch (SQLException e) {
            rollback(conn);
            log.error("SQLException crear recibo: ", e);
            return ResponseBuilder.error("No se pudo registrar el cobro: " + e.getMessage());
        } finally {
            close(conn);
        }
    }

    @Override
    public ResponseEntity<DefaultResponse<Recibo>> actualizar(Recibo r) {
        String error = validar(r);
        if (error != null) return ResponseBuilder.error(error);

        Connection conn = null;
        try {
            conn = dsManager.getDataSource();
            conn.setAutoCommit(false);

            try (PreparedStatement st = conn.prepareStatement(
                    "SELECT recestado FROM public.recibo WHERE recid = ? FOR UPDATE")) {
                st.setLong(1, r.getRecid());
                try (ResultSet rs = st.executeQuery()) {
                    if (!rs.next()) { conn.rollback(); return ResponseBuilder.error("Recibo no encontrado."); }
                    if (!"EMITIDO".equals(rs.getString("recestado"))) {
                        conn.rollback();
                        return ResponseBuilder.error("Solo se puede modificar un recibo emitido.");
                    }
                }
            }

            // Revertir cobros previos + instrumentos de medios, y borrar detalle/medios anteriores.
            revertirCobrosDetalle(conn, r.getRecid());
            revertirMedios(conn, r.getRecid(), false);
            try (PreparedStatement del = conn.prepareStatement("DELETE FROM public.recibo_detalle WHERE rdrecid = ?")) {
                del.setLong(1, r.getRecid());
                del.executeUpdate();
            }

            double total = 0;
            for (ReciboDetalle d : r.getDetalle()) total += d.getRdimporte();
            total = Math.round(total * 100.0) / 100.0;
            r.setRectotal(total);

            String errMedios = validarMedios(r, total);
            if (errMedios != null) { conn.rollback(); return ResponseBuilder.error(errMedios); }
            r.setRecformapago(formaPagoDe(r.getMedios()));

            try (PreparedStatement st = conn.prepareStatement("UPDATE public.recibo SET " +
                    "recfecha=?, recnrocobro=?, recsucursal=?, reccliid=?, reclirazon=?, recliruc=?, recmoneda=?, rectotal=?, " +
                    "recformapago=?, recobserva=? WHERE recid=?")) {
                int i = 1;
                st.setDate(i++, Date.valueOf(r.getRecfecha()));
                st.setString(i++, (r.getRecnrocobro() != null && !r.getRecnrocobro().isBlank()) ? r.getRecnrocobro().trim() : null);
                st.setString(i++, r.getRecsucursal());
                st.setLong(i++, r.getReccliid());
                st.setString(i++, r.getReclirazon());
                st.setString(i++, r.getRecliruc());
                st.setString(i++, r.getRecmoneda() != null ? r.getRecmoneda() : "PYG");
                st.setDouble(i++, r.getRectotal());
                st.setString(i++, r.getRecformapago() != null ? r.getRecformapago() : "EFECTIVO");
                st.setString(i++, r.getRecobserva());
                st.setLong(i, r.getRecid());
                st.executeUpdate();
            }

            insertarDetalleYCobrar(conn, r.getRecid(), r.getDetalle());
            crearMedios(conn, r);

            conn.commit();
            return ResponseBuilder.ok(cargar(conn, r.getRecid()));
        } catch (SQLException e) {
            rollback(conn);
            log.error("SQLException actualizar recibo: ", e);
            return ResponseBuilder.error("No se pudo modificar el cobro: " + e.getMessage());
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
                    "SELECT recestado FROM public.recibo WHERE recid = ? FOR UPDATE")) {
                st.setLong(1, id);
                try (ResultSet rs = st.executeQuery()) {
                    if (!rs.next()) { conn.rollback(); return ResponseBuilder.error("Recibo no encontrado."); }
                    estado = rs.getString("recestado");
                }
            }
            // Si estaba emitido, devolver el saldo a las cuotas y revertir los instrumentos de pago.
            if ("EMITIDO".equals(estado)) { revertirCobrosDetalle(conn, id); revertirMedios(conn, id, true); }

            try (PreparedStatement st = conn.prepareStatement("DELETE FROM public.recibo WHERE recid = ?")) {
                st.setLong(1, id);
                st.executeUpdate();
            }
            conn.commit();
            return ResponseBuilder.ok("Recibo eliminado.");
        } catch (SQLException e) {
            rollback(conn);
            log.error("SQLException eliminar recibo: ", e);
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
                    "SELECT recestado FROM public.recibo WHERE recid = ? FOR UPDATE")) {
                st.setLong(1, id);
                try (ResultSet rs = st.executeQuery()) {
                    if (!rs.next()) { conn.rollback(); return ResponseBuilder.error("Recibo no encontrado."); }
                    estado = rs.getString("recestado");
                }
            }
            if ("ANULADO".equals(estado)) { conn.rollback(); return ResponseBuilder.error("El recibo ya está anulado."); }

            revertirCobrosDetalle(conn, id);
            revertirMedios(conn, id, false);

            try (PreparedStatement st = conn.prepareStatement("UPDATE public.recibo SET " +
                    "recestado='ANULADO', recmotanul=?, recfecanul=NOW(), recusuanul=? WHERE recid=?")) {
                st.setString(1, motivo);
                st.setObject(2, usu);
                st.setLong(3, id);
                st.executeUpdate();
            }
            conn.commit();
            return ResponseBuilder.ok("Recibo anulado.");
        } catch (SQLException e) {
            rollback(conn);
            log.error("SQLException anular recibo: ", e);
            throw new RuntimeException(e);
        } finally {
            close(conn);
        }
    }

    @Override
    public ResponseEntity<DefaultResponse<String>> siguienteNumero() {
        try (Connection conn = dsManager.getDataSource()) {
            return ResponseBuilder.ok(calcularSiguienteNumeroCobro(conn));
        } catch (SQLException e) {
            log.error("SQLException siguienteNumero: ", e);
            throw new RuntimeException(e);
        }
    }

    // Próximo nº de cobro según el último recibo cargado: incrementa el número (o el último bloque
    // si viene con formato 001-001-0000012); si no hay recibos previos, arranca en "1".
    private String calcularSiguienteNumeroCobro(Connection conn) throws SQLException {
        String last = null;
        try (PreparedStatement st = conn.prepareStatement(
                "SELECT recnrocobro FROM public.recibo " +
                "WHERE recnrocobro IS NOT NULL AND recnrocobro <> '' ORDER BY recid DESC LIMIT 1");
             ResultSet rs = st.executeQuery()) {
            if (rs.next()) last = rs.getString("recnrocobro");
        }
        return siguienteDe(last);
    }

    static String siguienteDe(String last) {
        if (last == null || last.isBlank()) return "1";
        last = last.trim();
        if (last.contains("-")) {
            String[] parts = last.split("-");
            String ult = parts[parts.length - 1];
            String dig = ult.replaceAll("\\D", "");
            long n = (dig.isEmpty() ? 0 : Long.parseLong(dig)) + 1;
            parts[parts.length - 1] = String.format("%0" + Math.max(ult.length(), 1) + "d", n);
            return String.join("-", parts);
        }
        String dig = last.replaceAll("\\D", "");
        long n = (dig.isEmpty() ? 0 : Long.parseLong(dig)) + 1;
        // Conserva el relleno con ceros si lo tenía (ej. "0007" -> "0008").
        return (dig.length() > 1 && dig.startsWith("0")) ? String.format("%0" + dig.length() + "d", n) : String.valueOf(n);
    }

    // ---------- Helpers ----------
    // Inserta el detalle del recibo y aplica el cobro a cada cuota (misma transacción).
    private void insertarDetalleYCobrar(Connection conn, long recid, List<ReciboDetalle> detalle) throws SQLException {
        try (PreparedStatement st = conn.prepareStatement("INSERT INTO public.recibo_detalle(" +
                "rdrecid, rdcuoid, rddocid, rdnrofactura, rdnrocuota, rdvencimiento, rdimporte) " +
                "VALUES (?, ?, ?, ?, ?, ?, ?)")) {
            for (ReciboDetalle d : detalle) {
                st.setLong(1, recid);
                st.setLong(2, d.getRdcuoid());
                st.setObject(3, d.getRddocid());
                st.setString(4, d.getRdnrofactura());
                st.setObject(5, d.getRdnrocuota());
                st.setDate(6, d.getRdvencimiento() != null ? Date.valueOf(d.getRdvencimiento()) : null);
                st.setDouble(7, d.getRdimporte());
                st.addBatch();
                documentoService.aplicarCobro(conn, d.getRdcuoid(), d.getRdimporte());
            }
            st.executeBatch();
        }
    }

    // Devuelve el saldo cobrado por este recibo a cada cuota (para anular/modificar/eliminar).
    private void revertirCobrosDetalle(Connection conn, long recid) throws SQLException {
        try (PreparedStatement st = conn.prepareStatement(
                "SELECT rdcuoid, rdimporte FROM public.recibo_detalle WHERE rdrecid = ?")) {
            st.setLong(1, recid);
            try (ResultSet rs = st.executeQuery()) {
                while (rs.next()) {
                    documentoService.revertirCobro(conn, rs.getLong("rdcuoid"), rs.getDouble("rdimporte"));
                }
            }
        }
    }

    // ---------- Medios de pago (efectivo / transferencia / cheque) ----------

    private String validarMedios(Recibo r, double total) {
        if (r.getMedios() == null || r.getMedios().isEmpty()) return "Indicá el detalle de cobro (al menos una forma de pago).";
        double suma = 0;
        for (ReciboMedio m : r.getMedios()) {
            if (m.getRmimporte() <= 0) return "El importe de cada forma de pago debe ser mayor a cero.";
            String f = m.getRmforma();
            if (f == null) return "Falta la forma de pago de un medio.";
            if ("TRANSFERENCIA".equals(f) && (m.getCbaid() == null || m.getCbaid() <= 0)) return "Elegí la cuenta bancaria de la transferencia.";
            if ("CHEQUE".equals(f) && (m.getChbanid() == null || m.getChnumero() == null || m.getChnumero().isBlank()
                    || m.getChlibrador() == null || m.getChlibrador().isBlank() || m.getChfecemi() == null)) {
                return "Completá los datos del cheque (banco, número, librador y fecha).";
            }
            suma += m.getRmimporte();
        }
        suma = Math.round(suma * 100.0) / 100.0;
        if (Math.abs(suma - total) > 0.01) {
            return "El total de las formas de pago no coincide con el total del cobro.";
        }
        return null;
    }

    private String formaPagoDe(List<ReciboMedio> medios) {
        String forma = null;
        for (ReciboMedio m : medios) {
            if (forma == null) forma = m.getRmforma();
            else if (!forma.equals(m.getRmforma())) return "MIXTO";
        }
        return forma != null ? forma : "EFECTIVO";
    }

    // Crea el instrumento de cada medio (efectivo/movimiento bancario/cheque de tercero) y la fila de recibo_medio.
    private void crearMedios(Connection conn, Recibo r) throws SQLException {
        if (r.getMedios() == null) return;
        String moneda = r.getRecmoneda() != null ? r.getRecmoneda() : "PYG";
        try (PreparedStatement st = conn.prepareStatement("INSERT INTO public.recibo_medio(" +
                "rmrecid, rmforma, rmimporte, rmmbaid, rmchtid, rmefid) VALUES (?, ?, ?, ?, ?, ?)")) {
            for (ReciboMedio m : r.getMedios()) {
                Long mbaid = null, chtid = null, efid = null;
                BigDecimal imp = BigDecimal.valueOf(m.getRmimporte());
                String concepto = (m.getConcepto() != null && !m.getConcepto().isBlank())
                        ? m.getConcepto()
                        : ("Cobro " + (r.getRecnrocobro() != null ? r.getRecnrocobro() : "")
                           + (r.getReclirazon() != null ? " - " + r.getReclirazon() : ""));
                switch (m.getRmforma()) {
                    case "EFECTIVO": {
                        Efectivo e = new Efectivo();
                        e.setEforigen("COBRO");
                        e.setEfidref(r.getRecid());
                        e.setEftipo("INGRESO");
                        e.setEffecha(r.getRecfecha());
                        e.setEfmonto(m.getRmimporte());
                        e.setEfmoneda(moneda);
                        e.setEfconcepto(concepto);
                        e.setEfusucrea(r.getRecusucrea());
                        efid = efectivoService.registrarInterno(conn, e);
                        break;
                    }
                    case "TRANSFERENCIA": {
                        MovimientoBancario mov = new MovimientoBancario();
                        mov.setMbacbaid(m.getCbaid());
                        mov.setMbatipo("TRR");
                        mov.setMbafecha(r.getRecfecha());
                        mov.setMbaimporte(imp);
                        mov.setMbaconcepto(concepto);
                        mov.setMbarefext((m.getReferencia() != null && !m.getReferencia().isBlank())
                                ? m.getReferencia().trim()
                                : (r.getRecnrocobro() != null ? r.getRecnrocobro() : ""));
                        mov.setMbacontrapar((m.getContraparte() != null && !m.getContraparte().isBlank())
                                ? m.getContraparte().trim() : r.getReclirazon());
                        mov.setMbacontraruc(r.getRecliruc());
                        mov.setMbausucrea(r.getRecusucrea());
                        mov.setMbaorigid("CO");   // origen de negocio: Cobros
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
                        ch.setChtfecrec(r.getRecfecha());
                        ch.setChtimporte(imp);
                        ch.setChtmoneda(moneda);
                        ch.setChtcliid(r.getReccliid());
                        ch.setChtobserva(concepto);
                        ch.setChtusucrea(r.getRecusucrea());
                        ch.setChtorigid("CO");   // origen de negocio: Cobros
                        chtid = chequeTerceroService.recibirInterno(conn, ch);
                        break;
                    }
                    default:
                        throw new SQLException("Forma de pago inválida: " + m.getRmforma());
                }
                st.setLong(1, r.getRecid());
                st.setString(2, m.getRmforma());
                st.setDouble(3, m.getRmimporte());
                st.setObject(4, mbaid);
                st.setObject(5, chtid);
                st.setObject(6, efid);
                st.addBatch();
            }
            st.executeBatch();
        }
    }

    @Override
    public void revertirPorChequeDevuelto(Connection conn, long chtid) throws SQLException {
        // ¿A qué recibo pertenece este cheque?
        Long recid = null;
        try (PreparedStatement st = conn.prepareStatement(
                "SELECT rmrecid FROM public.recibo_medio WHERE rmchtid = ?")) {
            st.setLong(1, chtid);
            try (ResultSet rs = st.executeQuery()) {
                if (rs.next()) recid = rs.getLong("rmrecid");
            }
        }
        if (recid == null) return; // el cheque no proviene de un cobro: nada que revertir

        // Estado del recibo (bloqueamos la fila dentro de la transacción de la devolución).
        String estado;
        try (PreparedStatement st = conn.prepareStatement(
                "SELECT recestado FROM public.recibo WHERE recid = ? FOR UPDATE")) {
            st.setLong(1, recid);
            try (ResultSet rs = st.executeQuery()) {
                if (!rs.next()) return;
                estado = rs.getString("recestado");
            }
        }
        if (!"EMITIDO".equals(estado)) return; // ya anulado: nada que hacer

        // Devolver el saldo a las cuotas y revertir los DEMÁS instrumentos (el cheque devuelto queda como está).
        revertirCobrosDetalle(conn, recid);
        revertirMediosExcepto(conn, recid, chtid);
        // Marca el recibo ANULADO y coloca el motivo en el concepto (recobserva), conservando el que hubiera.
        try (PreparedStatement st = conn.prepareStatement("UPDATE public.recibo SET " +
                "recestado='ANULADO', recmotanul=?, recfecanul=NOW(), " +
                "recobserva = CASE WHEN recobserva IS NULL OR recobserva = '' THEN ? " +
                "                  ELSE recobserva || ' — ' || ? END " +
                "WHERE recid=?")) {
            st.setString(1, "Cobro revertido: cheque de tercero devuelto");
            st.setString(2, CONCEPTO_DEVOLUCION);
            st.setString(3, CONCEPTO_DEVOLUCION);
            st.setLong(4, recid);
            st.executeUpdate();
        }
    }

    private static final String CONCEPTO_DEVOLUCION = "Anulado por devolución de cheque";

    // Igual que revertirMedios (caso anular) pero conserva el cheque chtidExcluir (se está devolviendo,
    // queda DEVUELTO). Borra primero recibo_medio para liberar las FK antes de tocar los instrumentos.
    private void revertirMediosExcepto(Connection conn, long recid, long chtidExcluir) throws SQLException {
        List<Long> mbaids = new ArrayList<>(), chtids = new ArrayList<>(), efids = new ArrayList<>();
        try (PreparedStatement st = conn.prepareStatement(
                "SELECT rmmbaid, rmchtid, rmefid FROM public.recibo_medio WHERE rmrecid = ?")) {
            st.setLong(1, recid);
            try (ResultSet rs = st.executeQuery()) {
                while (rs.next()) {
                    Long mbaid = (Long) rs.getObject("rmmbaid");
                    Long chtid = (Long) rs.getObject("rmchtid");
                    Long efid = (Long) rs.getObject("rmefid");
                    if (mbaid != null) mbaids.add(mbaid);
                    if (chtid != null && chtid.longValue() != chtidExcluir) chtids.add(chtid);
                    if (efid != null) efids.add(efid);
                }
            }
        }
        try (PreparedStatement del = conn.prepareStatement("DELETE FROM public.recibo_medio WHERE rmrecid = ?")) {
            del.setLong(1, recid);
            del.executeUpdate();
        }
        for (Long mbaid : mbaids) movimientoBancarioService.anularInterno(conn, mbaid, "Cobro revertido: cheque devuelto", null);
        for (Long chtid : chtids) chequeTerceroService.revertirDeCobro(conn, chtid);
        for (Long efid : efids) efectivoService.anularInterno(conn, efid);
    }

    // Revierte los instrumentos de los medios de un recibo (anular/modificar/eliminar).
    // eliminando=true (borrado del cobro) borra físicamente el movimiento bancario y el efectivo;
    // false (anular/modificar) los deja ANULADO. El cheque de tercero siempre se borra (si sigue en cartera).
    // Se borran primero las filas de recibo_medio para liberar sus FK hacia los instrumentos.
    private void revertirMedios(Connection conn, long recid, boolean eliminando) throws SQLException {
        List<Long> mbaids = new ArrayList<>(), chtids = new ArrayList<>(), efids = new ArrayList<>();
        try (PreparedStatement st = conn.prepareStatement(
                "SELECT rmmbaid, rmchtid, rmefid FROM public.recibo_medio WHERE rmrecid = ?")) {
            st.setLong(1, recid);
            try (ResultSet rs = st.executeQuery()) {
                while (rs.next()) {
                    Long mbaid = (Long) rs.getObject("rmmbaid");
                    Long chtid = (Long) rs.getObject("rmchtid");
                    Long efid = (Long) rs.getObject("rmefid");
                    if (mbaid != null) mbaids.add(mbaid);
                    if (chtid != null) chtids.add(chtid);
                    if (efid != null) efids.add(efid);
                }
            }
        }
        // Borrar las filas de recibo_medio ANTES de tocar los instrumentos (FK rmmbaid/rmchtid/rmefid).
        try (PreparedStatement del = conn.prepareStatement("DELETE FROM public.recibo_medio WHERE rmrecid = ?")) {
            del.setLong(1, recid);
            del.executeUpdate();
        }
        for (Long mbaid : mbaids) {
            if (eliminando) movimientoBancarioService.eliminarInterno(conn, mbaid);
            else movimientoBancarioService.anularInterno(conn, mbaid, "Anulación de cobro", null);
        }
        for (Long chtid : chtids) chequeTerceroService.revertirDeCobro(conn, chtid);
        for (Long efid : efids) {
            if (eliminando) efectivoService.eliminarInterno(conn, efid);
            else efectivoService.anularInterno(conn, efid);
        }
    }

    private List<ReciboMedio> loadMedios(Connection conn, long recid) throws SQLException {
        List<ReciboMedio> lista = new ArrayList<>();
        try (PreparedStatement st = conn.prepareStatement(
                "SELECT * FROM public.recibo_medio WHERE rmrecid = ? ORDER BY rmid")) {
            st.setLong(1, recid);
            try (ResultSet rs = st.executeQuery()) {
                while (rs.next()) {
                    ReciboMedio m = new ReciboMedio();
                    m.setRmid(rs.getLong("rmid"));
                    m.setRmrecid(rs.getLong("rmrecid"));
                    m.setRmforma(rs.getString("rmforma"));
                    m.setRmimporte(rs.getDouble("rmimporte"));
                    m.setRmmbaid((Long) rs.getObject("rmmbaid"));
                    m.setRmchtid((Long) rs.getObject("rmchtid"));
                    m.setRmefid((Long) rs.getObject("rmefid"));
                    lista.add(m);
                }
            }
        }
        return lista;
    }

    private String validar(Recibo r) {
        if (r.getRecfecha() == null) return "La fecha es obligatoria.";
        if (r.getReccliid() <= 0) return "El cliente es obligatorio.";
        if (r.getDetalle() == null || r.getDetalle().isEmpty()) return "Seleccioná al menos una cuota a cobrar.";
        for (ReciboDetalle d : r.getDetalle()) {
            if (d.getRdcuoid() <= 0) return "Cuota inválida en el detalle.";
            if (d.getRdimporte() <= 0) return "El importe de cada cuota debe ser mayor a cero.";
        }
        return null;
    }

    private Recibo cargar(Connection conn, long id) throws SQLException {
        Recibo r;
        try (PreparedStatement st = conn.prepareStatement("SELECT * FROM public.recibo WHERE recid = ?")) {
            st.setLong(1, id);
            try (ResultSet rs = st.executeQuery()) {
                if (!rs.next()) return null;
                r = mapRow(rs);
            }
        }
        List<ReciboDetalle> det = new ArrayList<>();
        try (PreparedStatement st = conn.prepareStatement(
                "SELECT * FROM public.recibo_detalle WHERE rdrecid = ? ORDER BY rdid")) {
            st.setLong(1, id);
            try (ResultSet rs = st.executeQuery()) {
                while (rs.next()) {
                    ReciboDetalle d = new ReciboDetalle();
                    d.setRdid(rs.getLong("rdid"));
                    d.setRdrecid(rs.getLong("rdrecid"));
                    d.setRdcuoid(rs.getLong("rdcuoid"));
                    d.setRddocid((Long) rs.getObject("rddocid"));
                    d.setRdnrofactura(rs.getString("rdnrofactura"));
                    d.setRdnrocuota((Integer) rs.getObject("rdnrocuota"));
                    Date v = rs.getDate("rdvencimiento");
                    d.setRdvencimiento(v != null ? v.toLocalDate() : null);
                    d.setRdimporte(rs.getDouble("rdimporte"));
                    det.add(d);
                }
            }
        }
        r.setDetalle(det);
        r.setMedios(loadMedios(conn, id));
        return r;
    }

    private Recibo mapRow(ResultSet rs) throws SQLException {
        Recibo r = new Recibo();
        r.setRecid(rs.getLong("recid"));
        Date f = rs.getDate("recfecha");
        r.setRecfecha(f != null ? f.toLocalDate() : null);
        r.setRecnrocobro(rs.getString("recnrocobro"));
        r.setRecsucursal(rs.getString("recsucursal"));
        r.setReccliid(rs.getLong("reccliid"));
        r.setReclirazon(rs.getString("reclirazon"));
        r.setRecliruc(rs.getString("recliruc"));
        r.setRecmoneda(rs.getString("recmoneda"));
        r.setRectotal(rs.getDouble("rectotal"));
        r.setRecformapago(rs.getString("recformapago"));
        r.setRecobserva(rs.getString("recobserva"));
        r.setRecestado(rs.getString("recestado"));
        r.setRecmotanul(rs.getString("recmotanul"));
        Timestamp fa = rs.getTimestamp("recfecanul");
        r.setRecfecanul(fa != null ? fa.toLocalDateTime() : null);
        r.setRecusuanul((Integer) rs.getObject("recusuanul"));
        Timestamp cr = rs.getTimestamp("reccreated");
        r.setReccreated(cr != null ? cr.toLocalDateTime() : null);
        r.setRecusucrea((Integer) rs.getObject("recusucrea"));
        return r;
    }

    private void rollback(Connection conn) {
        if (conn != null) try { conn.rollback(); } catch (SQLException ex) { log.error("rollback: ", ex); }
    }

    private void close(Connection conn) {
        if (conn != null) try { conn.close(); } catch (SQLException ex) { log.error("close: ", ex); }
    }
}
