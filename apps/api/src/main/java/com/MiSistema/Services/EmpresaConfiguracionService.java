package com.MiSistema.Services;

import com.MiSistema.Modelos.EmpresaConfiguracion;

import java.sql.Connection;
import java.sql.SQLException;

public interface EmpresaConfiguracionService extends DefaultService<EmpresaConfiguracion> {
    /**
     * Depósito por defecto para la venta según la configuración operativa de la empresa:
     * devuelve el {@code deposito_default_id} solo si {@code usar_deposito_default_venta} está
     * activo y hay un depósito configurado; en cualquier otro caso devuelve {@code null}
     * (la venta debe usar el depósito elegido en pantalla). Participa de la transacción del llamador.
     */
    Long depositoVentaDefault(Connection conn) throws SQLException;

    /** ¿La empresa emite facturas electrónicas? (empresa_configuracion.es_facturador_electronico) */
    boolean esFacturadorElectronico(Connection conn) throws SQLException;
}
