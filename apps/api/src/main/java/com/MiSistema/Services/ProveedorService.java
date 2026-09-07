package com.MiSistema.Services;

import com.MiSistema.Modelos.Proveedor;
import com.MiSistema.ModelsDto.DefaultResponse;
import org.springframework.http.ResponseEntity;

import java.sql.Connection;
import java.sql.SQLException;

public interface ProveedorService extends DefaultService<Proveedor> {
    /** Busca un proveedor por RUC ignorando el dígito verificador (con o sin DV). */
    ResponseEntity<DefaultResponse<Proveedor>> buscarPorRuc(String ruc);

    /**
     * Devuelve el prvid del proveedor con ese RUC (ignorando DV); si no existe, lo crea
     * con los datos mínimos y devuelve el nuevo id. Participa de la transacción del llamador.
     */
    long resolverProveedorId(Connection conn, String ruc, String razon) throws SQLException;
}
