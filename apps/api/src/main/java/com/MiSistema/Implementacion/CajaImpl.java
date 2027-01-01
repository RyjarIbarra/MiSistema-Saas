package com.MiSistema.Implementacion;

import com.MiSistema.Config.SecurityUtils;
import com.MiSistema.Connection.ConnectionU;
import com.MiSistema.Connection.DataSourceManager;
import com.MiSistema.GlobalExceptionHandler.ResponseBuilder;
import com.MiSistema.Modelos.Caja;
import com.MiSistema.ModelsDto.DefaultResponse;
import com.MiSistema.ModelsDto.Filter.DefaultFilter;
import com.MiSistema.ModelsDto.Login.UserCredentials;
import com.MiSistema.Services.CajaService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

@Service
@RequiredArgsConstructor
@Slf4j
public class CajaImpl implements CajaService {

    private final DataSourceManager dsManager;
    private final ConnectionU connectionU;   // LicenciasMS (para leer el límite max_cajas de la licencia)

    @Override
    public ResponseEntity<DefaultResponse<Caja>> list(DefaultFilter defaultFilter) {
        List<Caja> arrayList = new ArrayList<>();
        try (Connection conn = dsManager.getDataSource();
             PreparedStatement stmt = conn.prepareStatement("SELECT * FROM public.caja " +
                     "WHERE (cajsucest ILIKE ? OR cajpuntoexp ILIKE ? OR cajnombre ILIKE ?) " +
                     "ORDER BY cajsucest, cajpuntoexp")
        ) {
            stmt.setString(1, "%" + defaultFilter.getTexto() + "%");
            stmt.setString(2, "%" + defaultFilter.getTexto() + "%");
            stmt.setString(3, "%" + defaultFilter.getTexto() + "%");

            try (ResultSet rs = stmt.executeQuery()) {
                while (rs.next()) {
                    arrayList.add(mapRow(rs));
                }
            }
            return ResponseBuilder.ok(arrayList, arrayList.size());
        } catch (SQLException e) {
            log.error("SQLException: ", e);
            throw new RuntimeException(e);
        }
    }

    @Override
    public ResponseEntity<DefaultResponse<Caja>> miCaja() {
        Caja caja = null;
        UserCredentials uc = SecurityUtils.getUserCredentials();
        if (uc == null || uc.getUser_id() <= 0) return ResponseBuilder.ok(caja);
        try (Connection conn = dsManager.getDataSource();
             PreparedStatement stmt = conn.prepareStatement(
                     "SELECT * FROM public.caja WHERE caj_usuario_id = ? AND cajactivo LIMIT 1")
        ) {
            stmt.setLong(1, uc.getUser_id());
            try (ResultSet rs = stmt.executeQuery()) {
                if (rs.next()) caja = mapRow(rs);
            }
        } catch (SQLException e) {
            log.error("SQLException miCaja: ", e);
            throw new RuntimeException(e);
        }
        return ResponseBuilder.ok(caja);
    }

    @Override
    public ResponseEntity<DefaultResponse<Caja>> getById(String sucest, String puntoexp) {
        try (Connection conn = dsManager.getDataSource();
             PreparedStatement stmt = conn.prepareStatement("SELECT * FROM public.caja WHERE cajsucest = ? AND cajpuntoexp = ?")
        ) {
            stmt.setString(1, sucest);
            stmt.setString(2, puntoexp);
            try (ResultSet rs = stmt.executeQuery()) {
                if (rs.next()) {
                    return ResponseBuilder.ok(mapRow(rs));
                }
            }
        } catch (SQLException e) {
            log.error("SQLException: ", e);
            throw new RuntimeException(e);
        }
        return ResponseBuilder.error("Caja no encontrada.");
    }

    @Override
    public ResponseEntity<DefaultResponse<Caja>> insert(Caja caja) {
        String limite = validarLimiteCajas();
        if (limite != null) return ResponseBuilder.error(limite);
        try (Connection conn = dsManager.getDataSource();
             PreparedStatement stmt = conn.prepareStatement("INSERT INTO public.caja(" +
                     "cajsucest, cajpuntoexp, cajnombre, cajactivo, caj_usuario_id, caj_tipdoc_def) VALUES (?, ?, ?, ?, ?, ?);")
        ) {
            stmt.setString(1, caja.getCajsucest());
            stmt.setString(2, caja.getCajpuntoexp());
            stmt.setString(3, caja.getCajnombre());
            stmt.setBoolean(4, caja.isCajactivo());
            stmt.setObject(5, caja.getCajUsuarioId());
            stmt.setString(6, blankToNull(caja.getCajTipdocDef()));
            stmt.execute();
            return ResponseBuilder.ok(caja);
        } catch (SQLException e) {
            if (esUsuarioDuplicado(e)) return ResponseBuilder.error("Ese usuario ya está asignado a otra caja.");
            log.error("SQLException: ", e);
            throw new RuntimeException(e);
        }
    }

    @Override
    public ResponseEntity<DefaultResponse<Caja>> update(Caja caja) {
        try (Connection conn = dsManager.getDataSource();
             PreparedStatement stmt = conn.prepareStatement("UPDATE public.caja SET " +
                     "cajnombre=?, cajactivo=?, caj_usuario_id=?, caj_tipdoc_def=? WHERE cajsucest=? AND cajpuntoexp=?;")
        ) {
            stmt.setString(1, caja.getCajnombre());
            stmt.setBoolean(2, caja.isCajactivo());
            stmt.setObject(3, caja.getCajUsuarioId());
            stmt.setString(4, blankToNull(caja.getCajTipdocDef()));
            stmt.setString(5, caja.getCajsucest());
            stmt.setString(6, caja.getCajpuntoexp());
            stmt.execute();
            return ResponseBuilder.ok(caja);
        } catch (SQLException e) {
            if (esUsuarioDuplicado(e)) return ResponseBuilder.error("Ese usuario ya está asignado a otra caja.");
            log.error("SQLException: ", e);
            throw new RuntimeException(e);
        }
    }

    // La violación del índice único uq_caja_usuario (un usuario en dos cajas).
    private boolean esUsuarioDuplicado(SQLException e) {
        String m = e.getMessage() != null ? e.getMessage() : "";
        return m.contains("uq_caja_usuario");
    }

    // Valida el tope de cajas de la licencia (licencias.max_cajas en LicenciasMS). null = OK.
    // max_cajas NULL o <= 0 significa SIN límite. Si la lectura falla, no bloquea (no rompe el alta).
    private String validarLimiteCajas() {
        UserCredentials uc = SecurityUtils.getUserCredentials();
        if (uc == null) return null;
        Integer max = null;
        try (Connection cu = connectionU.getConnection();
             PreparedStatement st = cu.prepareStatement("SELECT max_cajas FROM licencias WHERE id_licencia = ?")) {
            st.setLong(1, uc.getId_licencia());
            try (ResultSet rs = st.executeQuery()) {
                if (rs.next()) max = (Integer) rs.getObject("max_cajas");
            }
        } catch (SQLException e) {
            log.error("SQLException leyendo max_cajas: ", e);
            return null;
        }
        if (max == null || max <= 0) return null; // sin límite
        int actuales = contarCajas();
        if (actuales >= max) {
            return "Alcanzaste el límite de cajas de tu licencia (" + max + "). Contactá al administrador para ampliarlo.";
        }
        return null;
    }

    private int contarCajas() {
        try (Connection conn = dsManager.getDataSource();
             PreparedStatement st = conn.prepareStatement("SELECT count(*) AS n FROM public.caja");
             ResultSet rs = st.executeQuery()) {
            rs.next();
            return rs.getInt("n");
        } catch (SQLException e) {
            log.error("SQLException contando cajas: ", e);
            return 0;
        }
    }

    @Override
    public ResponseEntity<DefaultResponse<Caja>> delete(String sucest, String puntoexp) {
        try (Connection conn = dsManager.getDataSource();
             PreparedStatement stmt = conn.prepareStatement("DELETE FROM public.caja WHERE cajsucest=? AND cajpuntoexp=?;")
        ) {
            stmt.setString(1, sucest);
            stmt.setString(2, puntoexp);
            stmt.execute();
            return ResponseBuilder.ok(null);
        } catch (SQLException e) {
            log.error("SQLException: ", e);
            throw new RuntimeException(e);
        }
    }

    @Override
    public ResponseEntity<DefaultResponse<Caja>> actEstadoCaj(String sucest, String puntoexp) {
        try (Connection conn = dsManager.getDataSource();
             PreparedStatement stmt = conn.prepareStatement("UPDATE public.caja SET cajactivo = NOT cajactivo " +
                     "WHERE cajsucest = ? AND cajpuntoexp = ?;")
        ) {
            stmt.setString(1, sucest);
            stmt.setString(2, puntoexp);
            stmt.execute();
            return ResponseBuilder.ok(null);
        } catch (SQLException e) {
            log.error("SQLException: ", e);
            throw new RuntimeException(e);
        }
    }

    // La PK es compuesta (cajsucest, cajpuntoexp) — los overloads long del contrato genérico no aplican.
    @Override
    public ResponseEntity<DefaultResponse<Caja>> getById(long id) {
        return ResponseBuilder.error("Use getById(String sucest, String puntoexp).");
    }

    @Override
    public ResponseEntity<DefaultResponse<Caja>> delete(long id) {
        return ResponseBuilder.error("Use delete(String sucest, String puntoexp).");
    }

    private Caja mapRow(ResultSet rs) throws SQLException {
        Caja c = new Caja();
        c.setCajsucest(rs.getString("cajsucest"));
        c.setCajpuntoexp(rs.getString("cajpuntoexp"));
        c.setCajnombre(rs.getString("cajnombre"));
        c.setCajactivo(rs.getBoolean("cajactivo"));
        c.setCajUsuarioId((Integer) rs.getObject("caj_usuario_id"));
        c.setCajTipdocDef(rs.getString("caj_tipdoc_def"));
        return c;
    }

    private static String blankToNull(String s) { return (s == null || s.isBlank()) ? null : s; }
}
