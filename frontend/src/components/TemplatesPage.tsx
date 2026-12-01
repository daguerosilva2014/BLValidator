import { useState } from 'react'
import type { FormEvent } from 'react'
import {
  ArrowRight,
  CircleHelp,
  FileText,
  Layers2,
  Pencil,
  Plus,
  Search,
  Ship,
  Trash2,
  X,
} from 'lucide-react'
import { sectionLabels } from '../types'
import type { Carrier, Field, Section, Template } from '../types'
import { DemoBanner, Feedback } from './Feedback'
import { api, errorText } from '../api'

type Props = {
  templates: Template[]
  onReload: () => Promise<void>
  carriers: Carrier[]
  selectedId: string
  onSelect: (id: string) => void
  onManageCarriers: () => void
}

export function TemplatesPage({
  templates,
  onReload,
  carriers,
  selectedId,
  onSelect,
  onManageCarriers,
}: Props) {
  const [search, setSearch] = useState('')
  const [showTemplateForm, setShowTemplateForm] = useState(false)
  const [showFieldForm, setShowFieldForm] = useState(false)
  const [editingFieldId, setEditingFieldId] = useState<string | null>(null)
  const [templateName, setTemplateName] = useState('')
  const [fieldName, setFieldName] = useState('')
  const [fieldValue, setFieldValue] = useState('')
  const [fieldSection, setFieldSection] = useState<Section>('CONSIGNEE')
  const [error, setError] = useState('')
  const [notice, setNotice] = useState('')
  const [saving, setSaving] = useState(false)
  const selected = templates.find((template) => template.id === selectedId)
  const visibleTemplates = templates.filter((template) =>
    template.name.toLowerCase().includes(search.toLowerCase()),
  )
  const attached = carriers.filter(
    (carrier) => carrier.templateId === selectedId,
  )

  // Ejecuta una acción contra la API y, si sale bien, recarga los datos del servidor.
  async function save(action: () => Promise<void>, successNotice: string) {
    setSaving(true)
    setError('')
    setNotice('')
    try {
      await action()
      await onReload()
      setNotice(successNotice)
      return true
    } catch (exception) {
      setError(errorText(exception))
      return false
    } finally {
      setSaving(false)
    }
  }

  async function addTemplate(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    const name = templateName.trim()
    if (!name) {
      setError('Escribí un nombre para la plantilla.')
      return
    }
    let createdId = ''
    const saved = await save(async () => {
      createdId = (await api.createTemplate(name)).id
    }, 'Plantilla creada.')
    if (saved) {
      onSelect(createdId)
      setTemplateName('')
      setSearch('')
      setShowTemplateForm(false)
    }
  }

  function startFieldForm(field?: Field) {
    setEditingFieldId(field?.id ?? null)
    setFieldName(field?.name ?? '')
    setFieldValue(field?.expectedValue ?? '')
    setFieldSection(field?.section ?? 'CONSIGNEE')
    setShowFieldForm(true)
    setError('')
    setNotice('')
  }

  async function saveField(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    if (!selected) return
    const input = {
      section: fieldSection,
      name: fieldName.trim(),
      expectedValue: fieldValue.trim(),
    }
    if (!input.name || !input.expectedValue) {
      setError('Completá el nombre y el valor esperado.')
      return
    }
    const saved = await save(
      async () => {
        if (editingFieldId) {
          await api.updateField(selected.id, editingFieldId, input)
        } else {
          await api.addField(selected.id, input)
        }
      },
      editingFieldId ? 'Campo actualizado.' : 'Campo agregado.',
    )
    if (saved) {
      setShowFieldForm(false)
      setEditingFieldId(null)
    }
  }

  async function removeField(fieldId: string) {
    if (!selected) return
    const removed = await save(
      () => api.deleteField(selected.id, fieldId),
      'Campo eliminado.',
    )
    if (removed && editingFieldId === fieldId) {
      setShowFieldForm(false)
      setEditingFieldId(null)
    }
  }

  return (
    <>
      <div className="page-header">
        <div>
          <h1>Plantillas de validación</h1>
          <p>Definí los datos que deben aparecer en cada BL.</p>
        </div>
        <button
          className="button button-primary"
          onClick={() => {
            setError('')
            setNotice('')
            setShowTemplateForm(true)
            setShowFieldForm(false)
          }}
        >
          <Plus size={17} /> Nueva plantilla
        </button>
      </div>
      <DemoBanner />
      <Feedback error={error} notice={notice} />
      <div className="template-layout">
        <section
          className="template-list panel"
          aria-label="Lista de plantillas"
        >
          <div className="panel-header">
            <div>
              <h2>Plantillas</h2>
              <p>
                {templates.length}{' '}
                {templates.length === 1
                  ? 'plantilla disponible'
                  : 'plantillas disponibles'}
              </p>
            </div>
            <span className="count-badge">{templates.length}</span>
          </div>
          <div className="search-wrap">
            <Search size={16} />
            <input
              aria-label="Buscar plantilla"
              placeholder="Buscar plantilla"
              value={search}
              onChange={(event) => setSearch(event.target.value)}
            />
          </div>
          {showTemplateForm && (
            <form className="inline-form list-form" onSubmit={addTemplate}>
              <label htmlFor="template-name">Nombre de la plantilla</label>
              <input
                id="template-name"
                autoFocus
                maxLength={255}
                value={templateName}
                onChange={(event) => setTemplateName(event.target.value)}
                placeholder="Ej. Instrucción general"
              />
              <div className="form-actions">
                <button
                  type="button"
                  className="button button-quiet"
                  onClick={() => {
                    setShowTemplateForm(false)
                    setError('')
                  }}
                >
                  Cancelar
                </button>
                <button
                  className="button button-primary button-small"
                  type="submit"
                  disabled={saving}
                >
                  Crear plantilla
                </button>
              </div>
            </form>
          )}
          <div className="template-items">
            {visibleTemplates.length === 0 ? (
              <div className="list-empty">
                {templates.length === 0
                  ? 'Todavía no hay plantillas. Creá la primera.'
                  : `No encontramos plantillas para “${search}”.`}
              </div>
            ) : (
              visibleTemplates.map((template) => {
                const count = carriers.filter(
                  (carrier) => carrier.templateId === template.id,
                ).length
                return (
                  <button
                    key={template.id}
                    className={`template-item ${template.id === selectedId ? 'selected' : ''}`}
                    aria-pressed={template.id === selectedId}
                    onClick={() => {
                      onSelect(template.id)
                      setShowFieldForm(false)
                      setError('')
                      setNotice('')
                    }}
                  >
                    <span className="item-icon">
                      <FileText size={17} />
                    </span>
                    <span className="item-copy">
                      <strong>{template.name}</strong>
                      <small>
                        {count}{' '}
                        {count === 1
                          ? 'naviera asociada'
                          : 'navieras asociadas'}
                      </small>
                    </span>
                    <ArrowRight size={16} className="item-arrow" />
                  </button>
                )
              })
            )}
          </div>
          <div className="list-foot">
            <span>Una plantilla puede compartirse entre varias navieras.</span>
          </div>
        </section>
        <section className="detail panel" aria-label="Detalle de la plantilla">
          {selected ? (
            <>
              <div className="detail-header">
                <div className="detail-heading">
                  <span className="detail-icon">
                    <Layers2 size={20} />
                  </span>
                  <div>
                    <div className="detail-title-row">
                      <h2>{selected.name}</h2>
                      <span className="status-badge">
                        <span />{' '}
                        {attached.length ? 'Con navieras' : 'Sin navieras'}
                      </span>
                    </div>
                    <p>Datos que se comparan con el documento.</p>
                  </div>
                </div>
              </div>
              <div className="detail-body">
                <div className="detail-section">
                  <div className="section-heading">
                    <div>
                      <h3>Navieras asociadas</h3>
                      <p>
                        El prefijo del BL determina qué plantilla se utiliza.
                      </p>
                    </div>
                    <button className="text-action" onClick={onManageCarriers}>
                      Gestionar navieras <ArrowRight size={15} />
                    </button>
                  </div>
                  <div className="carrier-tags">
                    {attached.length === 0 ? (
                      <span className="muted">
                        Todavía no hay navieras asociadas.
                      </span>
                    ) : (
                      attached.map((carrier) => (
                        <span className="carrier-tag" key={carrier.id}>
                          <Ship size={14} /> {carrier.name}{' '}
                          <span>{carrier.prefix}</span>
                        </span>
                      ))
                    )}
                  </div>
                </div>
                <div className="section-separator" />
                <div className="section-heading fields-heading">
                  <div>
                    <h3>Datos a verificar</h3>
                    <p>Valores esperados para esta plantilla.</p>
                  </div>
                  <button
                    className="button button-secondary button-small"
                    onClick={() => startFieldForm()}
                  >
                    <Plus size={15} /> Agregar campo
                  </button>
                </div>
                {showFieldForm && (
                  <form className="inline-form field-form" onSubmit={saveField}>
                    <div className="form-title">
                      <strong>
                        {editingFieldId ? 'Editar campo' : 'Nuevo campo'}
                      </strong>
                      <button
                        type="button"
                        className="icon-button"
                        aria-label="Cerrar formulario"
                        onClick={() => {
                          setShowFieldForm(false)
                          setError('')
                        }}
                      >
                        <X size={17} />
                      </button>
                    </div>
                    <div className="form-grid">
                      <div>
                        <label htmlFor="field-section">Sección del BL</label>
                        <select
                          id="field-section"
                          value={fieldSection}
                          onChange={(event) =>
                            setFieldSection(event.target.value as Section)
                          }
                        >
                          <option value="CONSIGNEE">Consignee</option>
                          <option value="DESCRIPTION_OF_GOODS">
                            Description of goods
                          </option>
                        </select>
                      </div>
                      <div>
                        <label htmlFor="field-name">Nombre del campo</label>
                        <input
                          id="field-name"
                          value={fieldName}
                          onChange={(event) => setFieldName(event.target.value)}
                          placeholder="Ej. Identificación fiscal"
                        />
                      </div>
                      <div className="full-width">
                        <label htmlFor="field-value">Valor esperado</label>
                        <input
                          id="field-value"
                          value={fieldValue}
                          onChange={(event) =>
                            setFieldValue(event.target.value)
                          }
                          placeholder="Valor que debe aparecer en el BL"
                        />
                      </div>
                    </div>
                    <div className="form-actions">
                      <button
                        type="button"
                        className="button button-quiet"
                        onClick={() => {
                          setShowFieldForm(false)
                          setError('')
                        }}
                      >
                        Cancelar
                      </button>
                      <button
                        type="submit"
                        className="button button-primary button-small"
                        disabled={saving}
                      >
                        {editingFieldId ? 'Guardar cambios' : 'Agregar campo'}
                      </button>
                    </div>
                  </form>
                )}
                {(['CONSIGNEE', 'DESCRIPTION_OF_GOODS'] as Section[]).map(
                  (section) => {
                    const sectionFields = selected.fields.filter(
                      (field) => field.section === section,
                    )
                    return (
                      <div className="field-group" key={section}>
                        <div className="group-heading">
                          <span className="group-icon">
                            <FileText size={15} />
                          </span>
                          <strong>{sectionLabels[section]}</strong>
                          <span>
                            {sectionFields.length}{' '}
                            {sectionFields.length === 1 ? 'campo' : 'campos'}
                          </span>
                        </div>
                        {sectionFields.length === 0 ? (
                          <div className="empty-fields">
                            Todavía no hay campos en esta sección.
                          </div>
                        ) : (
                          <div className="field-rows">
                            {sectionFields.map((field) => (
                              <div className="field-row" key={field.id}>
                                <span className="field-name">{field.name}</span>
                                <span className="field-value">
                                  {field.expectedValue ?? 'Sin valor esperado'}
                                </span>
                                <div className="field-actions">
                                  <button
                                    className="icon-button edit-button"
                                    aria-label={`Editar campo ${field.name}`}
                                    title={`Editar ${field.name}`}
                                    onClick={() => startFieldForm(field)}
                                  >
                                    <Pencil size={15} />
                                  </button>
                                  <button
                                    className="icon-button delete-button"
                                    aria-label={`Eliminar campo ${field.name}`}
                                    title={`Eliminar ${field.name}`}
                                    disabled={saving}
                                    onClick={() => removeField(field.id)}
                                  >
                                    <Trash2 size={15} />
                                  </button>
                                </div>
                              </div>
                            ))}
                          </div>
                        )}
                      </div>
                    )
                  },
                )}
              </div>
              <div className="detail-footer">
                <span className="footer-icon">
                  <CircleHelp size={16} />
                </span>
                <span>
                  Las diferencias de mayúsculas, espacios, acentos y puntuación
                  no se consideran errores.
                </span>
              </div>
            </>
          ) : (
            <div className="detail-empty">
              <FileText size={24} />
              <h2>Elegí una plantilla</h2>
              <p>Seleccioná una plantilla para ver sus campos.</p>
            </div>
          )}
        </section>
      </div>
    </>
  )
}
