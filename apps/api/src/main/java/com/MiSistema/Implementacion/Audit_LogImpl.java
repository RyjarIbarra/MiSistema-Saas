package com.MiSistema.Implementacion;

import com.MiSistema.Connection.ConnectionU;
import com.MiSistema.Connection.DataSourceManager;
import com.MiSistema.Config.SecurityUtils;
import com.MiSistema.GlobalExceptionHandler.ResponseBuilder;
import com.MiSistema.ModelsDto.Audit.AuditLogDto;
import com.MiSistema.ModelsDto.DefaultResponse;
import com.MiSistema.ModelsDto.Filter.DefaultFilter;
import com.MiSistema.ModelsDto.Login.UserCredentials;
import com.MiSistema.Services.Audit_LogService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;

import java.sql.*;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
@Slf4j
public class Audit_LogImpl implements Audit_LogService {

    private final DataSourceManager dsManager;   // base del tenant (audit_log)
    private final ConnectionU connectionU;       // LicenciasMS (resolver username)

    @Override
    public void registrar(Connection conn, String accion, String entityType, Long entityId,
                          String modulo, String descripcion) throws SQLException {
        UserCredentials uc = SecurityUtils.getUserCredentials();
        Long userId = (uc != null && uc.getUser_id() > 0) ? uc.getUser_id() : null;
        String newData = "{\"modulo\":" + jsonStr(modulo) + ",\"descripcion\":" + jsonStr(descripcion) + "}";

        try (PreparedStatement st = conn.prepareStatement(
                "INSERT INTO public.audit_log(user_id, accion, entity_type, entity_id, new_data) " +
                "VALUES (?, ?, ?, ?, ?::jsonb)")) {
            st.setObject(1, userId);
            st.setString(2, accion);
            st.setString(3, entityType);
            st.setObject(4, entityId);
            st.setString(5, newData);
            st.executeUpdate();
        }
    }

    @Override
    public ResponseEntity<DefaultResponse<AuditLogDto>> list(DefaultFilter filtro) {
        String texto = filtro != null && filtro.getTexto() != null ? filtro.getTexto() : "";
        long limit = filtro != null ? filtro.getLimit() : 0;
        long offset = filtro != null ? filtro.getOffset() : 0;

        String where = "WHERE (a.accion ILIKE ? OR a.entity_type ILIKE ? OR a.new_data->>'descripcion' ILIKE ? " +
                "OR a.new_data->>'modulo' ILIKE ?) ";
        String sql = "SELECT a.log_id, a.created_at, a.user_id, a.accion, a.entity_type, " +
                "a.new_data->>'modulo' AS modulo, a.new_data->>'descripcion' AS descripcion " +
                "FROM public.audit_log a " + where + "ORDER BY a.created_at DESC, a.log_id DESC " +
                (limit > 0 ? "LIMIT ? OFFSET ?" : "");
        String countSql = "SELECT count(*) AS n FROM public.audit_log a " + where;

        List<AuditLogDto> lista = new ArrayList<>();
        long total = 0;
        try (Connection conn = dsManager.getDataSource();
             PreparedStatement stmt = conn.prepareStatement(sql);
             PreparedStatement cst = conn.prepareStatement(countSql)) {
            String like = "%" + texto + "%";
            for (int i = 1; i <= 4; i++) { stmt.setString(i, like); cst.setString(i, like); }
            if (limit > 0) { stmt.setLong(5, limit); stmt.setLong(6, offset); }

            try (ResultSet rs = cst.executeQuery()) { rs.next(); total = rs.getLong("n"); }

            List<Long> userIds = new ArrayList<>();
            try (ResultSet rs = stmt.executeQuery()) {
                while (rs.next()) {
                    AuditLogDto d = new AuditLogDto();
                    d.setLogId(rs.getLong("log_id"));
                    Timestamp ts = rs.getTimestamp("created_at");
                    d.setFecha(ts != null ? ts.toLocalDateTime() : null);
                    Object uidObj = rs.getObject("user_id");
                    Long uid = (uidObj != null) ? ((Number) uidObj).longValue() : null;
                    d.setUsuario(uid != null ? String.valueOf(uid) : "");   // se reemplaza por el username abajo
                    if (uid != null) userIds.add(uid);
                    d.setAccion(rs.getString("accion"));
                    d.setModulo(rs.getString("modulo"));
                    d.setDescripcion(rs.getString("descripcion"));
                    lista.add(d);
                }
            }
            // Resolver username desde LicenciasMS para los user_id presentes.
            Map<Long, String> nombres = resolverUsuarios(userIds);
            for (AuditLogDto d : lista) {
                try {
                    long uid = Long.parseLong(d.getUsuario());
                    d.setUsuario(nombres.getOrDefault(uid, "#" + uid));
                } catch (NumberFormatException ignore) { d.setUsuario("—"); }
            }
            return ResponseBuilder.ok(lista, total);
        } catch (SQLException e) {
            log.error("SQLException list audit_log: ", e);
            throw new RuntimeException(e);
        }
    }

    /** Mapa id_usuario → username leído de LicenciasMS (base del administrador) vía ConnectionU. */
    private Map<Long, String> resolverUsuarios(List<Long> ids) {
        Map<Long, String> map = new HashMap<>();
        if (ids.isEmpty()) return map;
        try (Connection conn = connectionU.getConnection();
             PreparedStatement st = conn.prepareStatement("SELECT id_usuario, username FROM public.usuarios")) {
            try (ResultSet rs = st.executeQuery()) {
                while (rs.next()) map.put(rs.getLong("id_usuario"), rs.getString("username"));
            }
        } catch (SQLException e) {
            log.error("No se pudo resolver usuarios del historial: ", e);
        }
        return map;
    }

    /** Serializa un String como literal JSON (con comillas y escape). null → "null". */
    private static String jsonStr(String s) {
        if (s == null) return "null";
        StringBuilder sb = new StringBuilder("\"");
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '"':  sb.append("\\\""); break;
                case '\\': sb.append("\\\\"); break;
                case '\n': sb.append("\\n");  break;
                case '\r': sb.append("\\r");  break;
                case '\t': sb.append("\\t");  break;
                default:   sb.append(c);
            }
        }
        return sb.append("\"").toString();
    }
}
