package com.MiSistema.Services;

import com.MiSistema.Modelos.Pedido;
import com.MiSistema.ModelsDto.Banco.ChequeFiltro;
import com.MiSistema.ModelsDto.DefaultResponse;
import org.springframework.http.ResponseEntity;

import java.sql.Connection;
import java.sql.SQLException;

public interface PedidoService {
    ResponseEntity<DefaultResponse<Pedido>> list(ChequeFiltro filtro);
    ResponseEntity<DefaultResponse<Pedido>> getById(long id);
    ResponseEntity<DefaultResponse<Pedido>> crear(Pedido pedido);       // crea en PENDIENTE
    ResponseEntity<DefaultResponse<Pedido>> actualizar(Pedido pedido);  // edita PENDIENTE (reemplaza detalle)
    ResponseEntity<DefaultResponse<String>> anular(long id, String motivo, Integer usu);
    ResponseEntity<DefaultResponse<String>> eliminar(long id);          // solo PENDIENTE

    /**
     * Marca un pedido como FACTURADO y lo enlaza al documento generado. Participa de la
     * transacción del llamador (Facturación Venta) para que el pase sea atómico: si el pedido
     * ya estaba facturado/anulado, lanza excepción y el documento hace rollback (evita doble factura).
     */
    void marcarFacturado(Connection conn, long pedid, long docid) throws SQLException;
}
