import { postData } from "../../js/apiService.js";
import { listCuentaBancaria, listBanco } from "../../js/apiEndpoints.js";
import { showWarningToast } from "../../js/toast.js";
import { importeFormato, quitarFormato, formatearImportes, ICON_ELIMINAR } from "../../js/utilidades.js";

/**
 * Componente reutilizable "Detalle de cobro": reparte un total en varias formas de pago
 * (efectivo / transferencia / cheque de tercero) y devuelve los medios al confirmar.
 *
 * Uso:
 *   const detalle = new DetalleCobro();
 *   detalle.abrir({ total, moneda, subtitulo, conceptoDefault, contraparteDefault,
 *                   onConfirmar: (medios) => { ... } });
 *
 * Cada medio devuelto: { forma, importe, cbaid, referencia, contraparte, chbanid, chnumero,
 *   chcuenta, chlibrador, chlibruc, chdiferido, chfecemi, chfecpago }.
 */
const SEG_SEL = "flex:1;display:flex;align-items:center;justify-content:center;gap:8px;height:44px;border-radius:10px;border:1.5px solid #38a169;background:#e9f6ee;color:#276749;font-weight:600;font-size:13px;cursor:pointer;";
const SEG_OFF = "flex:1;display:flex;align-items:center;justify-content:center;gap:8px;height:44px;border-radius:10px;border:1px solid #dfe3e8;background:#fff;color:#64748b;font-weight:500;font-size:13px;cursor:pointer;";
const FORMAS = { EFECTIVO: "Efectivo", TRANSFERENCIA: "Transferencia", CHEQUE: "Cheque" };

export class DetalleCobro {
    constructor() {
        this.moneda = "PYG";
        this.total = 0;
        this.medios = [];
        this.forma = "EFECTIVO";
        this.cbaidSel = 0;
        this.cuentasCombo = [];
        this.bancosCombo = [];
        this.conceptoDefault = "";
        this.contraparteDefault = "";
        this.onConfirmar = null;
        this._montar();
    }

    fmt(v) { return importeFormato(v || 0, this.moneda); }
    q(id) { return this.root.querySelector(`#${id}`); }
    _r2(v) { return Math.round((Number(v || 0) + Number.EPSILON) * 100) / 100; }

    _montar() {
        const overlay = document.createElement("div");
        overlay.className = "modal";
        overlay.id = "detalleCobroModal";
        overlay.innerHTML = `
            <div class="modal-content modal-content-vw" style="--modal-width: min(1300px, 95vw); width: min(1300px, 95vw); max-width: min(1300px, 95vw); max-height: 94vh; overflow: hidden; border: 0;">
                <div class="modal-header" style="background: var(--gradient-principal); border-radius: 12px 12px 0 0; padding: 11px 20px;">
                    <div style="display:flex; align-items:center; gap:10px;">
                        <div style="width:30px; height:30px; border-radius:8px; background:rgba(255,255,255,.18); display:flex; align-items:center; justify-content:center;">
                            <svg width="17" height="17" viewBox="0 0 24 24" fill="none" stroke="#fff" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><rect x="2" y="6" width="20" height="12" rx="2"/><circle cx="12" cy="12" r="2.5"/><path d="M6 12h.01M18 12h.01"/></svg>
                        </div>
                        <div style="display:flex; align-items:baseline; gap:10px;">
                            <h2 class="tituloform" style="color:#fff; margin:0; font-size:15px;">Detalle de cobro</h2>
                            <div id="dcSubtitulo" style="color:rgba(255,255,255,.85); font-size:11.5px;"></div>
                        </div>
                    </div>
                    <button type="button" id="btnCloseDetalleCobro" class="modal-close" style="color:#fff;">×</button>
                </div>
                <div class="modal-body" style="display:flex; gap:18px; align-items:stretch;">
                    <div style="flex:1.35; min-width:0; display:flex; flex-direction:column; gap:16px;">
                    <div style="border:1px solid #e6eaef; border-radius:10px; padding:10px 14px; background:#fbfdfc;">
                        <div style="display:flex; align-items:stretch;">
                            <div style="flex:1;"><div style="font-size:10px; color:#6b7785; text-transform:uppercase; letter-spacing:.04em; font-weight:600;">Total del cobro</div><strong id="dcTotal" style="display:block; font-size:16px; color:#1f2937; margin-top:1px;">0</strong></div>
                            <div style="width:1px; background:#e6eaef; margin:0 14px;"></div>
                            <div style="flex:1;"><div style="font-size:10px; color:#6b7785; text-transform:uppercase; letter-spacing:.04em; font-weight:600;">Asignado</div><strong id="dcAsignado" style="display:block; font-size:16px; color:#276749; margin-top:1px;">0</strong></div>
                            <div style="width:1px; background:#e6eaef; margin:0 14px;"></div>
                            <div style="flex:1;"><div style="font-size:10px; color:#6b7785; text-transform:uppercase; letter-spacing:.04em; font-weight:600;">Restante</div><strong id="dcRestante" style="display:block; font-size:16px; color:#c2410c; margin-top:1px;">0</strong></div>
                        </div>
                        <div style="height:6px; border-radius:999px; background:#eaeef1; margin-top:8px; overflow:hidden;"><div id="dcProgress" style="width:0%; height:100%; border-radius:999px; background:linear-gradient(90deg,#48bb78,#38a169); transition:width .2s;"></div></div>
                    </div>

                    <div style="border:1px solid #e6eaef; border-radius:12px; padding:18px;">
                        <div style="display:flex; gap:10px; margin-bottom:16px;">
                            <div id="dcSegEf" data-forma="EFECTIVO"><svg width="18" height="18" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.7" stroke-linecap="round" stroke-linejoin="round"><rect x="2" y="6" width="20" height="12" rx="2"/><circle cx="12" cy="12" r="2.5"/></svg> Efectivo</div>
                            <div id="dcSegTr" data-forma="TRANSFERENCIA"><svg width="18" height="18" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.7" stroke-linecap="round" stroke-linejoin="round"><path d="M3 8h14l-3-3M21 16H7l3 3"/></svg> Transferencia</div>
                            <div id="dcSegCh" data-forma="CHEQUE"><svg width="18" height="18" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.7" stroke-linecap="round" stroke-linejoin="round"><rect x="2" y="5" width="20" height="14" rx="2"/><path d="M2 10h20M6 15h5"/></svg> Cheque</div>
                        </div>

                        <div style="display:flex; gap:14px; align-items:flex-end; margin-bottom:14px;">
                            <div style="width:220px;">
                                <label for="dcImporte">Importe *</label>
                                <input type="text" id="dcImporte" class="form-control input-estilizado" data-importe autocomplete="off" style="text-align:right; font-weight:600;">
                            </div>
                            <div id="dcUsarRestante" style="height:36px; display:flex; align-items:center; color:#38a169; font-size:12px; font-weight:600; cursor:pointer; gap:5px;">
                                <svg width="15" height="15" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M20 6 9 17l-5-5"/></svg> Usar el restante
                            </div>
                        </div>

                        <div id="dcGrpEfectivo" style="display:flex; align-items:center; gap:10px; padding:12px 14px; border-radius:9px; background:#f1f8f4; border:1px solid #d9ecdf; color:#3f6b52; font-size:12.5px;">
                            <svg width="18" height="18" viewBox="0 0 24 24" fill="none" stroke="#38a169" stroke-width="1.7" stroke-linecap="round" stroke-linejoin="round"><circle cx="12" cy="12" r="9"/><path d="M9 12l2 2 4-4"/></svg>
                            El efectivo se registra en el libro de caja (origen Cobro). No requiere datos adicionales.
                        </div>

                        <div id="dcGrpTransfer" hidden>
                            <label>Cuenta bancaria de destino *</label>
                            <div id="dcCuentasList" style="display:flex; flex-direction:column; gap:8px;"></div>
                            <div class="row mb-2" style="margin-top:10px;">
                                <div class="col-6" style="padding-right:unset;"><label for="dcTrRef">Referencia</label><input type="text" id="dcTrRef" class="form-control input-estilizado" placeholder="Nº de operación / comprobante" autocomplete="off"></div>
                                <div class="col-6"><label for="dcTrContra">Contraparte</label><input type="text" id="dcTrContra" class="form-control input-estilizado" placeholder="Origen de la transferencia" autocomplete="off"></div>
                            </div>
                        </div>

                        <div id="dcGrpCheque" hidden>
                            <div class="row mb-2">
                                <div class="col-4" style="padding-right:unset;"><label for="dcChBanco">Banco girado *</label><select id="dcChBanco" class="form-select input-estilizado"></select></div>
                                <div class="col-4" style="padding-right:unset;"><label for="dcChNumero">Nº cheque *</label><input type="text" id="dcChNumero" class="form-control input-estilizado" placeholder="0001234" autocomplete="off"></div>
                                <div class="col-4"><label for="dcChCuenta">Cuenta</label><input type="text" id="dcChCuenta" class="form-control input-estilizado" placeholder="Opcional" autocomplete="off"></div>
                            </div>
                            <div class="row mb-2">
                                <div class="col-7" style="padding-right:unset;"><label for="dcChLibrador">Librador *</label><input type="text" id="dcChLibrador" class="form-control input-estilizado" placeholder="Nombre del librador" autocomplete="off"></div>
                                <div class="col-5"><label for="dcChRuc">RUC librador</label><input type="text" id="dcChRuc" class="form-control input-estilizado" placeholder="Opcional" autocomplete="off"></div>
                            </div>
                            <div class="row mb-2" style="align-items:flex-start;">
                                <div class="col-4" style="padding-right:unset;">
                                    <label for="dcChFecEmi">Fecha de emisión *</label>
                                    <input type="date" id="dcChFecEmi" class="form-control input-estilizado">
                                    <div style="margin-top:8px;">
                                        <label class="switch mb-0"><input type="checkbox" id="dcChDiferido"><span class="slider"></span></label>
                                        <span style="font-size:12.5px; color:#475569; margin-left:8px; vertical-align:middle;">Diferido</span>
                                    </div>
                                </div>
                                <div class="col-4" style="padding-right:unset;"><label for="dcChFecPago">Fecha de pago</label><input type="date" id="dcChFecPago" class="form-control input-estilizado" disabled></div>
                                <div class="col-4" style="display:flex; flex-direction:column;">
                                    <label class="d-block">&nbsp;</label>
                                    <button type="button" id="btnAgregarMedioCheque" class="btn-primary" style="white-space:nowrap;"><i class="fa-solid fa-plus"></i> Agregar forma de pago</button>
                                </div>
                            </div>
                        </div>

                        <div id="dcAgregarWrap" style="display:flex; justify-content:flex-end; margin-top:16px;">
                            <button type="button" id="btnAgregarMedio" class="btn-primary"><i class="fa-solid fa-plus"></i> Agregar forma de pago</button>
                        </div>
                    </div>
                    </div>

                    <div style="flex:1; min-width:0; display:flex; flex-direction:column;">
                        <div style="font-size:13px; font-weight:700; color:#334155; margin-bottom:10px;">Formas de pago agregadas</div>
                        <div class="table-container" style="flex:1;">
                            <table>
                                <thead><tr class="sm"><th>Forma</th><th>Detalle</th><th class="text-right">Importe</th><th style="text-align:center; width:60px;">Quitar</th></tr></thead>
                                <tbody id="dcMediosBody"><tr class="sm"><td colspan="4"><div class="empty-detail"><div><i class="fa-solid fa-money-bill-transfer"></i><p>Agregá las formas de pago hasta cubrir el total</p></div></div></td></tr></tbody>
                            </table>
                        </div>
                    </div>
                </div>
                <div class="modal-footer" style="justify-content:space-between; align-items:center;">
                    <span id="dcFooterMsg" style="font-size:12.5px; color:#c2410c;"></span>
                    <div style="display:flex; gap:12px;">
                        <button type="button" id="btnCancelDetalleCobro" class="btn btn-secondary">Cancelar</button>
                        <button type="button" id="btnConfirmarCobro" class="btn btn-primary"><i class="fa-solid fa-check"></i> Confirmar cobro</button>
                    </div>
                </div>
            </div>`;
        document.body.appendChild(overlay);
        this.root = overlay;

        this.q("dcSegEf").addEventListener("click", () => this._seleccionarForma("EFECTIVO"));
        this.q("dcSegTr").addEventListener("click", () => this._seleccionarForma("TRANSFERENCIA"));
        this.q("dcSegCh").addEventListener("click", () => this._seleccionarForma("CHEQUE"));
        this.q("dcUsarRestante").addEventListener("click", () => { this.q("dcImporte").value = this.fmt(this._restante()); });
        this.q("dcChDiferido").addEventListener("change", () => {
            const dif = this.q("dcChDiferido").checked;
            this.q("dcChFecPago").disabled = !dif;
            if (!dif) this.q("dcChFecPago").value = "";
        });
        this.q("btnAgregarMedio").addEventListener("click", () => this._agregarMedio());
        this.q("btnAgregarMedioCheque").addEventListener("click", () => this._agregarMedio());
        this.q("btnConfirmarCobro").addEventListener("click", () => this._confirmar());
        this.q("btnCancelDetalleCobro").addEventListener("click", () => this.cerrar());
        this.q("btnCloseDetalleCobro").addEventListener("click", () => this.cerrar());
        overlay.addEventListener("click", (e) => { if (e.target === overlay) this.cerrar(); });
    }

    async abrir({ total, moneda, subtitulo = "", conceptoDefault = "", contraparteDefault = "", onConfirmar } = {}) {
        this.moneda = moneda || "PYG";
        this.total = this._r2(total);
        this.medios = [];
        this.conceptoDefault = conceptoDefault || "";
        this.contraparteDefault = contraparteDefault || "";
        this.onConfirmar = onConfirmar || null;
        this.q("dcSubtitulo").textContent = subtitulo || "";
        this.q("dcTotal").textContent = this.fmt(this.total);
        this._seleccionarForma("EFECTIVO");
        this._limpiarLinea();
        this._renderMedios();
        this.root.classList.add("active");
        await this._cargarCombos();
        formatearImportes(this.moneda);
        this.q("dcImporte").value = this.fmt(this.total);
    }
    cerrar() { this.root.classList.remove("active"); }

    async _cargarCombos() {
        const [cta, ban] = await Promise.all([
            postData(listCuentaBancaria, { texto: "", limit: 1000, offset: 0 }, "Cuenta bancaria"),
            postData(listBanco, { texto: "", limit: 1000, offset: 0 }, "Banco")
        ]);
        this.cuentasCombo = cta.success ? (cta.objectsList || []) : [];
        this.bancosCombo = ban.success ? (ban.objectsList || []) : [];
        this._renderCuentas();
        this.q("dcChBanco").innerHTML = this.bancosCombo.filter((b) => b.banactivo !== false)
            .map((b) => `<option value="${b.banid}">${b.bannombre}</option>`).join("");
    }

    _renderCuentas() {
        const list = this.q("dcCuentasList");
        const ctas = this.cuentasCombo.filter((c) => (c.cbamoneda || "PYG") === this.moneda && c.cbaactivo !== false);
        if (!ctas.length) {
            this.cbaidSel = 0;
            list.innerHTML = `<div style="padding:12px 14px;border:1px dashed #cbd5e1;border-radius:10px;color:#94a3b8;font-size:12.5px;">No hay cuentas bancarias activas en ${this.moneda}. Cargá una en Bancos → Cuentas.</div>`;
            return;
        }
        if (!ctas.some((c) => c.cbaid === this.cbaidSel)) this.cbaidSel = ctas[0].cbaid;
        list.innerHTML = ctas.map((c) => {
            const sel = c.cbaid === this.cbaidSel;
            return `
            <div data-cbaid="${c.cbaid}" style="display:flex;align-items:center;gap:12px;padding:11px 14px;border-radius:10px;cursor:pointer;border:${sel ? "1.5px solid #38a169;background:#f1f8f4" : "1px solid #e2e6ea;background:#fff"};">
                <div style="width:36px;height:36px;border-radius:9px;background:${sel ? "#e2f3e9" : "#f1f4f7"};display:flex;align-items:center;justify-content:center;">
                    <svg width="19" height="19" viewBox="0 0 24 24" fill="none" stroke="${sel ? "#38a169" : "#94a3b8"}" stroke-width="1.7" stroke-linecap="round" stroke-linejoin="round"><path d="M3 21h18M4 10h16M12 3l8 4H4l8-4M6 10v11M12 10v11M18 10v11"/></svg>
                </div>
                <div style="flex:1;">
                    <div style="font-size:13px;font-weight:600;color:${sel ? "#1f2937" : "#475569"};">${c.cbaalias || ""}${c.bannombre ? " · " + c.bannombre : ""}</div>
                    <div style="font-size:11.5px;color:#94a3b8;margin-top:1px;">${c.cbanumero ? "Nº " + c.cbanumero : ""}${c.cbatitular ? " · " + c.cbatitular : ""}</div>
                </div>
                <span style="font-size:10.5px;font-weight:700;color:${sel ? "#276749" : "#64748b"};background:${sel ? "#dcefe3" : "#eef1f4"};border-radius:6px;padding:2px 7px;">${(c.cbamoneda || "PYG")}</span>
                ${sel ? '<div style="width:20px;height:20px;border-radius:50%;background:#38a169;display:flex;align-items:center;justify-content:center;"><svg width="12" height="12" viewBox="0 0 24 24" fill="none" stroke="#fff" stroke-width="3" stroke-linecap="round" stroke-linejoin="round"><path d="M20 6 9 17l-5-5"/></svg></div>' : ""}
            </div>`;
        }).join("");
        list.querySelectorAll("[data-cbaid]").forEach((el) => el.addEventListener("click", () => { this.cbaidSel = Number(el.dataset.cbaid); this._renderCuentas(); }));
    }

    _seleccionarForma(f) {
        this.forma = f;
        this.q("dcSegEf").setAttribute("style", f === "EFECTIVO" ? SEG_SEL : SEG_OFF);
        this.q("dcSegTr").setAttribute("style", f === "TRANSFERENCIA" ? SEG_SEL : SEG_OFF);
        this.q("dcSegCh").setAttribute("style", f === "CHEQUE" ? SEG_SEL : SEG_OFF);
        this.q("dcGrpEfectivo").hidden = f !== "EFECTIVO";
        this.q("dcGrpTransfer").hidden = f !== "TRANSFERENCIA";
        this.q("dcGrpCheque").hidden = f !== "CHEQUE";
        this.q("dcAgregarWrap").style.display = f === "CHEQUE" ? "none" : "flex";
    }
    _limpiarLinea() {
        ["dcChNumero", "dcChCuenta", "dcChLibrador", "dcChRuc", "dcChFecEmi", "dcChFecPago", "dcTrRef", "dcTrContra"].forEach((id) => { this.q(id).value = ""; });
        this.q("dcChDiferido").checked = false;
        this.q("dcChFecPago").disabled = true;
    }
    _restante() {
        const asignado = this.medios.reduce((a, m) => a + m.importe, 0);
        return this._r2(this.total - asignado);
    }
    _actualizarResumen() {
        const asignado = this._r2(this.medios.reduce((a, m) => a + m.importe, 0));
        const restante = this._r2(this.total - asignado);
        this.q("dcAsignado").textContent = this.fmt(asignado);
        this.q("dcRestante").textContent = this.fmt(restante);
        this.q("dcProgress").style.width = (this.total > 0 ? Math.min(100, (asignado / this.total) * 100) : 0) + "%";
        const completo = Math.abs(restante) <= 0.01 && this.medios.length > 0;
        this.q("dcRestante").style.color = completo ? "#276749" : "#c2410c";
        this.q("dcFooterMsg").textContent = completo ? "Total cubierto — listo para confirmar." : (restante > 0 ? `Falta asignar ${this.fmt(restante)} para confirmar` : "");
        this.q("dcFooterMsg").style.color = completo ? "#276749" : "#c2410c";
        const btn = this.q("btnConfirmarCobro");
        btn.disabled = !completo;
        btn.style.opacity = completo ? "1" : ".55";
        btn.style.cursor = completo ? "pointer" : "not-allowed";
    }
    _renderMedios() {
        const tb = this.q("dcMediosBody");
        if (!this.medios.length) {
            tb.innerHTML = `<tr class="sm"><td colspan="4"><div class="empty-detail"><div><i class="fa-solid fa-money-bill-transfer"></i><p>Agregá las formas de pago hasta cubrir el total</p></div></div></td></tr>`;
        } else {
            tb.innerHTML = this.medios.map((m, i) => `
                <tr class="sm">
                    <td><span style="display:inline-flex;align-items:center;font-size:12px;font-weight:600;color:#276749;background:#e9f6ee;border-radius:7px;padding:3px 9px;">${FORMAS[m.forma] || m.forma}</span></td>
                    <td style="color:#475569;">${m.detalle || "—"}</td>
                    <td class="text-right" style="font-weight:600;">${this.fmt(m.importe)}</td>
                    <td style="text-align:center;"><button type="button" class="btn-icon" data-quitar="${i}" title="Quitar" style="color:#dc2626;">${ICON_ELIMINAR}</button></td>
                </tr>`).join("");
            tb.querySelectorAll("[data-quitar]").forEach((b) => b.addEventListener("click", () => { this.medios.splice(Number(b.dataset.quitar), 1); this._renderMedios(); }));
        }
        this._actualizarResumen();
    }
    _agregarMedio() {
        const forma = this.forma;
        const importe = quitarFormato(this.q("dcImporte").value, this.moneda) || 0;
        if (importe <= 0) { showWarningToast("Importe", "Ingresá un importe mayor a cero.", 2500); return; }
        if (importe - this._restante() > 0.01) { showWarningToast("Importe", "El importe supera el restante del cobro.", 2500); return; }

        const m = { forma, importe, detalle: "" };
        if (forma === "TRANSFERENCIA") {
            if (!this.cbaidSel) { showWarningToast("Cuenta", "Elegí la cuenta bancaria.", 2500); return; }
            m.cbaid = this.cbaidSel;
            m.referencia = this.q("dcTrRef").value.trim() || null;
            m.contraparte = this.q("dcTrContra").value.trim() || this.contraparteDefault || null;
            const c = this.cuentasCombo.find((x) => x.cbaid === this.cbaidSel);
            const ctaTxt = c ? `${c.cbaalias || ""}${c.bannombre ? " · " + c.bannombre : ""}` : "";
            m.detalle = ctaTxt + (m.referencia ? ` · Ref: ${m.referencia}` : "");
        } else if (forma === "CHEQUE") {
            const banid = Number(this.q("dcChBanco").value || 0);
            const numero = this.q("dcChNumero").value.trim();
            const librador = this.q("dcChLibrador").value.trim();
            const fecemi = this.q("dcChFecEmi").value;
            const diferido = this.q("dcChDiferido").checked;
            const fecpago = this.q("dcChFecPago").value;
            if (!banid || !numero || !librador || !fecemi) { showWarningToast("Cheque", "Completá banco, número, librador y fecha de emisión.", 3000); return; }
            if (diferido && (!fecpago || fecpago <= fecemi)) { showWarningToast("Cheque", "Un cheque diferido requiere fecha de pago posterior a la emisión.", 3000); return; }
            Object.assign(m, {
                chbanid: banid, chnumero: numero, chcuenta: this.q("dcChCuenta").value.trim() || null,
                chlibrador: librador, chlibruc: this.q("dcChRuc").value.trim() || null,
                chdiferido: diferido, chfecemi: fecemi, chfecpago: diferido ? fecpago : null
            });
            const bancoTxt = this.q("dcChBanco").options[this.q("dcChBanco").selectedIndex]?.text || "";
            m.detalle = `${bancoTxt} Nº ${numero} · ${librador}`;
        }
        this.medios.push(m);
        this._renderMedios();
        this._limpiarLinea();
        this.q("dcImporte").value = this.fmt(this._restante());
    }
    _confirmar() {
        if (Math.abs(this._restante()) > 0.01) { showWarningToast("Detalle incompleto", "El total de las formas de pago debe cubrir el total del cobro.", 3000); return; }
        if (this.onConfirmar) this.onConfirmar(this.medios.slice());
    }
}

export default DetalleCobro;
