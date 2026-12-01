import { useState } from 'react'
import type { FormEvent } from 'react'
import { ArrowLeft, ArrowRight, Plus, Ship, X } from 'lucide-react'
import type { Carrier, Template } from '../types'
import { Feedback } from './Feedback'
import { api, errorText } from '../api'

type Props = {
  templates: Template[]
  carriers: Carrier[]
  onReload: () => Promise<void>
  onOpenTemplate: (id: string) => void
  onBack: () => void
  // Solo un ADMIN crea y edita navieras; el backend lo exige igual con 403.
  canManage: boolean
}

export function CarriersPage({
  templates,
  carriers,
  onReload,
  onOpenTemplate,
  onBack,
  canManage,
}: Props) {
  const [showForm, setShowForm] = useState(false)
  const [editingId, setEditingId] = useState<string | null>(null)
  const [name, setName] = useState('')
  const [prefix, setPrefix] = useState('')
  const [templateId, setTemplateId] = useState(templates[0]?.id ?? '')
  const [error, setError] = useState('')
  const [notice, setNotice] = useState('')
  const [saving, setSaving] = useState(false)

  function startForm(carrier?: Carrier) {
    setEditingId(carrier?.id ?? null)
    setName(carrier?.name ?? '')
    setPrefix(carrier?.prefix ?? '')
    setTemplateId(carrier?.templateId ?? templates[0]?.id ?? '')
    setShowForm(true)
    setError('')
    setNotice('')
  }

  async function saveCarrier(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    const input = { name: name.trim(), prefix: prefix.trim(), templateId }
    if (!input.name || !input.prefix || !input.templateId) {
      setError('Completá todos los datos de la naviera.')
      return
    }
    // La regla de prefijos superpuestos la aplica el backend; acá solo se muestra su mensaje.
    setSaving(true)
    setError('')
    setNotice('')
    try {
      if (editingId) {
        await api.updateCarrier(editingId, input)
      } else {
        await api.createCarrier(input)
      }
      await onReload()
      setShowForm(false)
      setNotice(editingId ? 'Naviera actualizada.' : 'Naviera agregada.')
      setEditingId(null)
    } catch (exception) {
      setError(errorText(exception))
    } finally {
      setSaving(false)
    }
  }

  return (
    <>
      <div className="page-header">
        <div>
          <h1>Navieras</h1>
          <p>Asociá cada naviera a su prefijo y plantilla.</p>
        </div>
        {canManage && (
          <button
            className="button button-primary"
            onClick={() => startForm()}
          >
            <Plus size={17} /> Nueva naviera
          </button>
        )}
      </div>
      <Feedback error={error} notice={notice} />
      {!canManage && (
        <p className="muted">
          Solo un administrador puede crear o editar navieras.
        </p>
      )}
      <section className="carriers-panel panel" aria-label="Lista de navieras">
        <div className="panel-header carriers-header">
          <div>
            <h2>Navieras asociadas</h2>
            <p>Una plantilla puede utilizarse en varias navieras.</p>
          </div>
          <span className="count-badge">{carriers.length}</span>
        </div>
        {showForm && (
          <form className="inline-form carrier-form" onSubmit={saveCarrier}>
            <div className="form-title">
              <strong>{editingId ? 'Editar naviera' : 'Nueva naviera'}</strong>
              <button
                type="button"
                className="icon-button"
                aria-label="Cerrar formulario"
                onClick={() => {
                  setShowForm(false)
                  setError('')
                }}
              >
                <X size={17} />
              </button>
            </div>
            <div className="form-grid carrier-grid">
              <div>
                <label htmlFor="carrier-name">Nombre</label>
                <input
                  id="carrier-name"
                  value={name}
                  onChange={(event) => setName(event.target.value)}
                  placeholder="Nombre de la naviera"
                />
              </div>
              <div>
                <label htmlFor="carrier-prefix">Prefijo del BL</label>
                <input
                  id="carrier-prefix"
                  value={prefix}
                  onChange={(event) => setPrefix(event.target.value)}
                  placeholder="Ej. ABC"
                />
              </div>
              <div>
                <label htmlFor="carrier-template">Plantilla</label>
                <select
                  id="carrier-template"
                  value={templateId}
                  onChange={(event) => setTemplateId(event.target.value)}
                >
                  {templates.map((template) => (
                    <option value={template.id} key={template.id}>
                      {template.name}
                    </option>
                  ))}
                </select>
              </div>
            </div>
            <p className="form-hint">
              {templates.length === 0
                ? 'Primero creá una plantilla para poder asociarla.'
                : 'Los prefijos no pueden ser iguales ni superponerse entre sí.'}
            </p>
            <div className="form-actions">
              <button
                type="button"
                className="button button-quiet"
                onClick={() => {
                  setShowForm(false)
                  setError('')
                }}
              >
                Cancelar
              </button>
              <button
                type="submit"
                className="button button-primary button-small"
                disabled={saving || templates.length === 0}
              >
                {editingId ? 'Guardar cambios' : 'Agregar naviera'}
              </button>
            </div>
          </form>
        )}
        <div className="table-wrap">
          <table>
            <thead>
              <tr>
                <th>Naviera</th>
                <th>Prefijo</th>
                <th>Plantilla asociada</th>
                <th>
                  <span className="sr-only">Acciones</span>
                </th>
              </tr>
            </thead>
            <tbody>
              {carriers.length === 0 && (
                <tr>
                  <td colSpan={4} className="muted">
                    Todavía no hay navieras.
                  </td>
                </tr>
              )}
              {carriers.map((carrier) => (
                <tr key={carrier.id}>
                  <td>
                    <div className="table-name">
                      <span className="table-icon">
                        <Ship size={16} />
                      </span>
                      <strong>{carrier.name}</strong>
                    </div>
                  </td>
                  <td>
                    <span className="prefix">{carrier.prefix}</span>
                  </td>
                  <td>
                    {templates.find(
                      (template) => template.id === carrier.templateId,
                    )?.name ?? 'Sin plantilla'}
                  </td>
                  <td>
                    <div className="table-actions">
                      {canManage && (
                        <button
                          className="table-link"
                          onClick={() => startForm(carrier)}
                        >
                          Editar
                        </button>
                      )}
                      <button
                        className="table-link"
                        onClick={() => onOpenTemplate(carrier.templateId)}
                      >
                        Ver plantilla <ArrowRight size={15} />
                      </button>
                    </div>
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
        <div className="table-footer">
          <span>
            {carriers.length} {carriers.length === 1 ? 'naviera' : 'navieras'}
          </span>
          <button className="back-link" onClick={onBack}>
            <ArrowLeft size={15} /> Volver a plantillas
          </button>
        </div>
      </section>
    </>
  )
}
