package com.MiSistema.Implementacion;

import com.MiSistema.Connection.DataSourceManager;
import com.MiSistema.GlobalExceptionHandler.ResponseBuilder;
import com.MiSistema.Modelos.Efectivo;
import com.MiSistema.ModelsDto.DefaultResponse;
import com.MiSistema.ModelsDto.Filter.DefaultFilter;
import com.MiSistema.Services.EfectivoService;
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
public class EfectivoImpl implements EfectivoService {

    private final DataSourceManager dsManager;

    @Override
    public ResponseEntity<DefaultResponse<Efectivo>> list(DefaultFilter filtro) {
        String texto = filtro.getTexto() != null ? filtro.getTexto() : "";
        String sql = "SELECT * FROM public.efectivo " +
                "WHERE (eforigen ILIKE ? OR efconcepto ILIKE ?) " +
                "ORDER BY effecha DESC, efid DESC LIMIT ? OFFSET ?";
        String countSql = "SELECT count(*) AS total FROM public.efectivo WHERE (eforigen ILIKE ? OR efconcepto ILIKE ?)";
        List<Efectivo> lista = new ArrayList<>();
        long total;
        try (Connection conn = dsManager.getDataSource();
             PreparedStatement st = conn.prepareStatement(sql);
             PreparedStatement stC = conn.prepareStatement(countSql)) {
            String like = "%" + texto + "%";
            st.setString(1, like); st.setString(2, like);
            st.setLong(3, filtro.getLimit() > 0 ? filtro.getLimit() : 100);
            st.setLong(4, filtro.getOffset());
            stC.setString(1, like); stC.setString(2, like);
            try (ResultSet rs = stC.executeQuery()) { rs.next(); total = rs.getLong("total"); }
            try (ResultSet rs = st.executeQuery()) { while (rs.next()) lista.add(mapRow(rs)); }
            return ResponseBuilder.ok(lista, total);
        } catch (SQLException e) {
            log.error("SQLException list efectivo: ", e);
            throw new RuntimeException(e);
        }
    }

    @Override
    public long registrarInterno(Connection conn, Efectivo e) throws SQLException {
        try (PreparedStatement st = conn.prepareStatement("INSERT INTO public.efectivo(" +
                "eforigen, efidref, eftipo, effecha, efmonto, efmoneda, efconcepto, efusucrea) " +
                "VALUES (?, ?, ?, ?, ?, ?, ?, ?) RETURNING efid")) {
            st.setString(1, e.getEforigen());
            st.setObject(2, e.getEfidref());
            st.setString(3, e.getEftipo() != null ? e.getEftipo() : "INGRESO");
            st.setDate(4, e.getEffecha() != null ? Date.valueOf(e.getEffecha()) : Date.valueOf(java.time.LocalDate.now()));
            st.setDouble(5, e.getEfmonto());
            st.setString(6, e.getEfmoneda() != null ? e.getEfmoneda() : "PYG");
            st.setString(7, e.getEfconcepto());
            st.setObject(8, e.getEfusucrea());
            try (ResultSet rs = st.executeQuery()) { rs.next(); return rs.getLong("efid"); }
        }
    }

    @Override
    public void anularInterno(Connection conn, long efid) throws SQLException {
        try (PreparedStatement st = conn.prepareStatement(
                "UPDATE public.efectivo SET efestado = 'ANULADO' WHERE efid = ? AND efestado = 'VIGENTE'")) {
            st.setLong(1, efid);
            st.executeUpdate();
        }
    }

    @Override
    public void eliminarInterno(Connection conn, long efid) throws SQLException {
        try (PreparedStatement st = conn.prepareStatement(
                "DELETE FROM public.efectivo WHERE efid = ?")) {
            st.setLong(1, efid);
            st.executeUpdate();
        }
    }

    private Efectivo mapRow(ResultSet rs) throws SQLException {
        Efectivo e = new Efectivo();
        e.setEfid(rs.getLong("efid"));
        e.setEforigen(rs.getString("eforigen"));
        e.setEfidref((Long) rs.getObject("efidref"));
        e.setEftipo(rs.getString("eftipo"));
        Date f = rs.getDate("effecha");
        e.setEffecha(f != null ? f.toLocalDate() : null);
        e.setEfmonto(rs.getDouble("efmonto"));
        e.setEfmoneda(rs.getString("efmoneda"));
        e.setEfconcepto(rs.getString("efconcepto"));
        e.setEfestado(rs.getString("efestado"));
        Timestamp c = rs.getTimestamp("efcreated");
        e.setEfcreated(c != null ? c.toLocalDateTime() : null);
        e.setEfusucrea((Integer) rs.getObject("efusucrea"));
        return e;
    }
}
