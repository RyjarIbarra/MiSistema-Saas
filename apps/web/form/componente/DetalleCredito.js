import { importeFormato, quitarFormato, formatearImportes } from "../../js/utilidades.js";
import { showWarningToast } from "../../js/toast.js";

/**
 * Componente reutilizable "Condiciones de Crédito": captura la cantidad de cuotas y la entrega inicial
 * de una venta/compra a crédito. Se usa igual en Venta y en Compra.
 *
 * Uso:
 *   const credito = new DetalleCredito();
 *   credito.abrir({ total, moneda, entidadLabel: "Cliente"|"Proveedor", entidadNombre, comprobante,
 *                   totalLabel: "Total de la factura", cuotas, entrega, observacion,
 *                   onConfirmar: ({ cuotas, entrega, observacion }) => { ... } });
 */
export class DetalleCredito {
    constructor() {
        this.moneda = "PYG";
        this.total = 0;
        this.onConfirmar = null;
        this._montar();
    }

    fmt(v) { return importeFormato(v || 0, this.moneda); }
    q(id) { return this.root.querySelector(`#${id}`); }

    _montar() {
        const overlay = document.createElement("div");
        overlay.className = "modal";
        overlay.id = "detalleCreditoModal";
        overlay.innerHTML = `
            <div class="modal-content modal-content-cobro">
                <div class="modal-header">
                    <h2 class="tituloform">Condiciones de Crédito</h2>
                    <button type="button" id="dcredClose" class="modal-close">×</button>
                </div>
                <div class="modal-body">
                    <div class="cobro-resumen">
                        <div class="cobro-resumen-item">
                            <span id="dcredEntidadLabel">Cliente</span>
                            <strong id="dcredEntidad">-</strong>
                        </div>
                        <div class="cobro-resumen-item">
                            <span>Comprobante</span>
                            <strong id="dcredComprobante">-</strong>
                        </div>
                        <div class="cobro-resumen-item cobro-resumen-total">
                            <span id="dcredTotalLabel">Total</span>
                            <strong id="dcredTotal">0</strong>
                        </div>
                    </div>

                    <form id="dcredForm">
                        <div class="row mb-2">
                            <div class="col-4">
                                <label for="dcredCuotas">Cantidad de cuotas *</label>
                                <input type="number" id="dcredCuotas" class="form-control input-estilizado" min="1" step="1" data-required="true" autocomplete="off">
                            </div>
                            <div class="col-4">
                                <label for="dcredEntrega">Entrega inicial</label>
                                <input type="text" id="dcredEntrega" class="form-control input-estilizado" data-importe autocomplete="off">
                            </div>
                            <div class="col-4">
                                <label for="dcredSaldo">Saldo financiado</label>
                                <input type="text" id="dcredSaldo" class="form-control input-estilizado" readonly>
                            </div>
                        </div>
                        <div class="row">
                            <div class="col-12">
                                <label for="dcredObserva">Observación</label>
                                <textarea id="dcredObserva" class="form-control input-estilizado" rows="3" placeholder="Acuerdo de cuotas, vencimiento o nota interna"></textarea>
                            </div>
                        </div>
                    </form>
                </div>
                <div class="modal-footer">
                    <button type="button" id="dcredCancel" class="btn btn-secondary">Cancelar</button>
                    <button type="button" id="dcredConfirmar" class="btn btn-primary">Confirmar crédito</button>
                </div>
            </div>`;
        document.body.appendChild(overlay);
        this.root = overlay;

        this.q("dcredEntrega").addEventListener("input", () => this._recalcular());
        this.q("dcredEntrega").addEventListener("blur", () => this._recalcular());
        this.q("dcredConfirmar").addEventListener("click", () => this._confirmar());
        this.q("dcredCancel").addEventListener("click", () => this.cerrar());
        this.q("dcredClose").addEventListener("click", () => this.cerrar());
        overlay.addEventListener("click", (e) => { if (e.target === overlay) this.cerrar(); });
    }

    async abrir({ total, moneda, entidadLabel = "Cliente", entidadNombre = "", comprobante = "",
                  totalLabel = "Total", cuotas = 1, entrega = 0, observacion = "", onConfirmar } = {}) {
        this.moneda = moneda || "PYG";
        this.total = Math.round((Number(total || 0)) * 100) / 100;
        this.onConfirmar = onConfirmar || null;
        this.q("dcredEntidadLabel").textContent = entidadLabel;
        this.q("dcredEntidad").textContent = entidadNombre || "-";
        this.q("dcredComprobante").textContent = comprobante || "-";
        this.q("dcredTotalLabel").textContent = totalLabel;
        this.q("dcredTotal").textContent = this.fmt(this.total);
        this.q("dcredCuotas").value = cuotas > 0 ? cuotas : 1;
        this.q("dcredObserva").value = observacion || "";
        this.root.classList.add("active");
        formatearImportes(this.moneda);
        this.q("dcredEntrega").value = this.fmt(entrega || 0);
        this._recalcular();
        setTimeout(() => { this.q("dcredCuotas").focus(); this.q("dcredCuotas").select(); }, 60);
    }
    cerrar() { this.root.classList.remove("active"); }

    _entrega() { return quitarFormato(this.q("dcredEntrega").value, this.moneda) || 0; }
    _recalcular() {
        const saldo = Math.max(this.total - this._entrega(), 0);
        this.q("dcredSaldo").value = this.fmt(saldo);
    }
    _confirmar() {
        const cuotas = Number(this.q("dcredCuotas").value || 0);
        const entrega = this._entrega();
        if (!Number.isInteger(cuotas) || cuotas <= 0) {
            showWarningToast("Cuotas inválidas", "La cantidad de cuotas debe ser mayor a cero.", 2500);
            this.q("dcredCuotas").focus();
            return;
        }
        if (entrega < 0 || entrega > this.total) {
            showWarningToast("Entrega inválida", "La entrega inicial no puede ser mayor al total.", 2500);
            this.q("dcredEntrega").focus();
            return;
        }
        if (this.onConfirmar) this.onConfirmar({ cuotas, entrega, observacion: this.q("dcredObserva").value.trim() });
    }
}

export default DetalleCredito;
