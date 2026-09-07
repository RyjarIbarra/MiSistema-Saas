package com.MiSistema.Services;

import com.MiSistema.Modelos.Compra;
import com.MiSistema.Modelos.CompraMedio;
import com.MiSistema.ModelsDto.Banco.ChequeFiltro;
import com.MiSistema.ModelsDto.Compra.CuotaCompraPendienteDto;
import com.MiSistema.ModelsDto.DefaultResponse;
import org.springframework.http.ResponseEntity;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;

public interface CompraService {
    ResponseEntity<DefaultResponse<Compra>> list(ChequeFiltro filtro);
    ResponseEntity<DefaultResponse<Compra>> getById(long id);
    /** Crea la compra en BORRADOR con su detalle. Calcula el IVA y los totales. */
    ResponseEntity<DefaultResponse<Compra>> crear(Compra compra);
    /** Edita una compra en BORRADOR (reemplaza el detalle). */
    ResponseEntity<DefaultResponse<Compra>> actualizar(Compra compra);
    /**
     * BORRADOR → CONFIRMADA: ingresa la mercadería al stock (ENTRADA por depósito). Si la compra es a
     * CONTADO, {@code medios} (obligatorios, que cubran el total) paga en el acto creando los instrumentos.
     */
    ResponseEntity<DefaultResponse<String>> confirmar(long id, Integer usu, List<CompraMedio> medios);
    /** → ANULADA: si estaba confirmada, revierte el stock (SALIDA). */
    ResponseEntity<DefaultResponse<String>> anular(long id, String motivo, Integer usu);
    /** Elimina una compra en BORRADOR. */
    ResponseEntity<DefaultResponse<String>> eliminar(long id);

    /** Cuotas pendientes de pago (saldo > 0) de un proveedor, para el módulo de Pagos. */
    ResponseEntity<DefaultResponse<CuotaCompraPendienteDto>> cuotasPendientes(long prvid);

    /**
     * Aplica un pago a una cuota de compra: descuenta {@code importe} de su saldo y la marca PAGADA al
     * llegar a 0. Participa de la transacción del Pago (dueño de compra_cuota es CompraImpl).
     */
    void aplicarPago(Connection conn, long ccuid, double importe) throws SQLException;

    /** Revierte un pago sobre una cuota de compra (al anular el pago): devuelve el saldo y la deja PENDIENTE. */
    void revertirPago(Connection conn, long ccuid, double importe) throws SQLException;
}
