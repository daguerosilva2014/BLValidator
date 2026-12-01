// @vitest-environment jsdom
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import {
  cleanup,
  fireEvent,
  render,
  screen,
  waitFor,
  within,
} from '@testing-library/react'
import App from './App'
import type { BlHistory, Carrier, Template } from './types'

// Backend falso en memoria: responde las mismas rutas y errores que la API real.
type FakeBackend = {
  templates: Template[]
  carriers: Carrier[]
  bls: BlHistory[]
  uploadResult?: BlHistory
  down: boolean
}

let backend: FakeBackend
let nextId = 0

function json(status: number, body?: unknown) {
  return Promise.resolve(
    new Response(body === undefined ? null : JSON.stringify(body), {
      status,
      headers: { 'Content-Type': 'application/json' },
    }),
  )
}

async function fakeFetch(input: string, init: RequestInit = {}) {
  if (backend.down) throw new TypeError('Failed to fetch')
  const method = init.method ?? 'GET'
  const path = input.replace('/api/v1', '')
  const body =
    typeof init.body === 'string' ? JSON.parse(init.body) : undefined
  let match: RegExpMatchArray | null

  if (method === 'GET' && path === '/templates') return json(200, backend.templates)
  if (method === 'POST' && path === '/templates') {
    const template = { id: `t${++nextId}`, name: body.name, fields: [] }
    backend.templates.push(template)
    return json(201, template)
  }
  if ((match = path.match(/^\/templates\/([^/]+)\/fields(?:\/([^/]+))?$/))) {
    const template = backend.templates.find((t) => t.id === match![1])
    if (!template) return json(404, { message: 'La plantilla no está disponible' })
    if (method === 'POST') {
      const field = { id: `f${++nextId}`, ...body }
      template.fields.push(field)
      return json(201, field)
    }
    if (method === 'PUT') {
      template.fields = template.fields.map((f) =>
        f.id === match![2] ? { id: f.id, ...body } : f,
      )
      return json(200, { id: match[2], ...body })
    }
    if (method === 'DELETE') {
      template.fields = template.fields.filter((f) => f.id !== match![2])
      return json(204)
    }
  }
  if (method === 'GET' && path === '/carriers') return json(200, backend.carriers)
  if ((match = path.match(/^\/carriers(?:\/([^/]+))?$/))) {
    const prefix = body.prefix.toUpperCase()
    const overlaps = backend.carriers.some(
      (c) =>
        c.id !== match![1] &&
        (c.prefix.startsWith(prefix) || prefix.startsWith(c.prefix)),
    )
    if (overlaps) {
      return json(400, { message: 'El prefijo ya existe o se superpone con otro' })
    }
    const carrier = { id: match[1] ?? `c${++nextId}`, ...body, prefix }
    backend.carriers = match[1]
      ? backend.carriers.map((c) => (c.id === match![1] ? carrier : c))
      : [...backend.carriers, carrier]
    return json(match[1] ? 200 : 201, carrier)
  }
  if (method === 'GET' && path === '/processed-bls') {
    return json(
      200,
      backend.bls.map((bl) => {
        const latest = bl.attempts.at(-1)!
        return {
          blId: bl.blId,
          blNumber: bl.blNumber,
          processedAt: latest.createdAt,
          status: latest.status,
          errorReason: latest.errorReason,
        }
      }),
    )
  }
  if (method === 'POST' && path === '/processed-bls') {
    backend.bls.push(backend.uploadResult!)
    return json(201, backend.uploadResult)
  }
  if ((match = path.match(/^\/processed-bls\/([^/]+)$/))) {
    const bl = backend.bls.find((b) => b.blId === match![1])
    return bl ? json(200, bl) : json(404, { message: 'El BL no está disponible' })
  }
  return json(500)
}

beforeEach(() => {
  nextId = 0
  backend = {
    down: false,
    bls: [],
    templates: [
      {
        id: 'general',
        name: 'Instrucción general',
        fields: [
          {
            id: 'nombre',
            section: 'CONSIGNEE',
            name: 'Nombre',
            expectedValue: 'Empresa Ejemplo S.A.',
          },
        ],
      },
      { id: 'alternativa', name: 'Instrucción alternativa', fields: [] },
    ],
    carriers: [
      {
        id: 'atl',
        name: 'Naviera del Atlántico',
        prefix: 'ATL',
        templateId: 'general',
      },
    ],
  }
  vi.stubGlobal('fetch', vi.fn(fakeFetch))
})

afterEach(() => {
  cleanup()
  vi.unstubAllGlobals()
})

async function renderLoaded() {
  render(<App />)
  await screen.findByRole('heading', { name: 'Instrucción general' })
}

describe('configuración de plantillas y navieras', () => {
  it('carga las plantillas desde la API', async () => {
    await renderLoaded()
    expect(screen.getByText('Empresa Ejemplo S.A.')).toBeTruthy()
    expect(screen.getByText(/empresa de ejemplo/i)).toBeTruthy()
    expect(fetch).toHaveBeenCalledWith('/api/v1/templates', undefined)
  })

  it('muestra un error claro si el backend no responde y permite reintentar', async () => {
    backend.down = true
    render(<App />)
    expect(await screen.findByText(/No se pudo conectar con el servidor/)).toBeTruthy()

    backend.down = false
    fireEvent.click(screen.getByRole('button', { name: 'Reintentar' }))
    expect(
      await screen.findByRole('heading', { name: 'Instrucción general' }),
    ).toBeTruthy()
  })

  it('crea una plantilla y le agrega un campo', async () => {
    await renderLoaded()
    fireEvent.click(screen.getByRole('button', { name: 'Nueva plantilla' }))
    fireEvent.change(screen.getByLabelText('Nombre de la plantilla'), {
      target: { value: 'Plantilla de prueba' },
    })
    fireEvent.click(screen.getByRole('button', { name: 'Crear plantilla' }))
    expect(
      await screen.findByRole('heading', { name: 'Plantilla de prueba' }),
    ).toBeTruthy()

    fireEvent.click(screen.getByRole('button', { name: 'Agregar campo' }))
    fireEvent.change(screen.getByLabelText('Nombre del campo'), {
      target: { value: 'Referencia' },
    })
    fireEvent.change(screen.getByLabelText('Valor esperado'), {
      target: { value: 'Dato de ejemplo' },
    })
    const form = screen.getByLabelText('Nombre del campo').closest('form')!
    fireEvent.click(within(form).getByRole('button', { name: 'Agregar campo' }))
    expect(await screen.findByText('Dato de ejemplo')).toBeTruthy()
    expect(backend.templates.at(-1)!.fields).toHaveLength(1)
  })

  it('edita un campo existente', async () => {
    await renderLoaded()
    fireEvent.click(screen.getByRole('button', { name: 'Editar campo Nombre' }))
    fireEvent.change(screen.getByLabelText('Valor esperado'), {
      target: { value: 'Nuevo valor' },
    })
    fireEvent.click(screen.getByRole('button', { name: 'Guardar cambios' }))
    expect(await screen.findByText('Nuevo valor')).toBeTruthy()
    expect(screen.queryByText('Empresa Ejemplo S.A.')).toBeNull()
  })

  it('cierra la edición si se elimina el campo que se estaba editando', async () => {
    await renderLoaded()
    fireEvent.click(screen.getByRole('button', { name: 'Editar campo Nombre' }))
    fireEvent.click(screen.getByRole('button', { name: 'Eliminar campo Nombre' }))
    await waitFor(() =>
      expect(screen.queryByText('Empresa Ejemplo S.A.')).toBeNull(),
    )
    expect(screen.queryByRole('button', { name: 'Guardar cambios' })).toBeNull()
  })

  it('edita una naviera sin rechazar su propio prefijo', async () => {
    await renderLoaded()
    fireEvent.click(screen.getByRole('button', { name: 'Navieras' }))
    const row = screen.getByText('Naviera del Atlántico').closest('tr')!
    fireEvent.click(within(row).getByRole('button', { name: 'Editar' }))
    fireEvent.change(screen.getByLabelText('Nombre'), {
      target: { value: 'Naviera editada' },
    })
    fireEvent.click(screen.getByRole('button', { name: 'Guardar cambios' }))
    expect(await screen.findByText('Naviera editada')).toBeTruthy()
  })

  it('muestra el mensaje del backend al rechazar un prefijo superpuesto', async () => {
    await renderLoaded()
    fireEvent.click(screen.getByRole('button', { name: 'Navieras' }))
    fireEvent.click(screen.getByRole('button', { name: 'Nueva naviera' }))
    fireEvent.change(screen.getByLabelText('Nombre'), {
      target: { value: 'Naviera prueba' },
    })
    fireEvent.change(screen.getByLabelText('Prefijo del BL'), {
      target: { value: 'ATLZ' },
    })
    fireEvent.click(screen.getByRole('button', { name: 'Agregar naviera' }))
    expect(
      await screen.findByText('El prefijo ya existe o se superpone con otro'),
    ).toBeTruthy()
    expect(screen.queryByText('Naviera prueba')).toBeNull()
  })

  it('conserva la plantilla seleccionada al volver de navieras', async () => {
    await renderLoaded()
    fireEvent.click(screen.getByRole('button', { name: /Instrucción alternativa/ }))
    fireEvent.click(screen.getByRole('button', { name: 'Navieras' }))
    fireEvent.click(screen.getByRole('button', { name: 'Volver a plantillas' }))
    expect(
      screen.getByRole('heading', { name: 'Instrucción alternativa' }),
    ).toBeTruthy()
  })

  it('filtra la lista de plantillas', async () => {
    await renderLoaded()
    fireEvent.change(screen.getByLabelText('Buscar plantilla'), {
      target: { value: 'alternativa' },
    })
    expect(
      screen.getByRole('button', { name: /Instrucción alternativa/ }),
    ).toBeTruthy()
    expect(screen.queryByRole('button', { name: /Instrucción general/ })).toBeNull()
  })
})

describe('BL procesados', () => {
  function uploadPdf() {
    const input = screen.getByLabelText('Documento PDF')
    const file = new File(['%PDF-1.4'], 'bl.pdf', { type: 'application/pdf' })
    fireEvent.change(input, { target: { files: [file] } })
    fireEvent.click(screen.getByRole('button', { name: 'Validar BL' }))
  }

  it('sube un PDF y muestra el resultado de cada campo', async () => {
    backend.uploadResult = {
      blId: 'bl1',
      blNumber: 'ATL123',
      attempts: [
        {
          id: 'a1',
          createdAt: '2026-12-01T10:00:00Z',
          status: 'REJECTED',
          errorReason: null,
          fields: [
            {
              section: 'CONSIGNEE',
              name: 'Nombre',
              expectedValue: 'Empresa Ejemplo S.A.',
              foundValue: 'Empresa Ejemplo',
              result: 'MISMATCH',
            },
            {
              section: 'DESCRIPTION_OF_GOODS',
              name: 'Carga',
              expectedValue: 'Café',
              foundValue: null,
              result: 'MISSING',
            },
          ],
        },
      ],
    }
    await renderLoaded()
    fireEvent.click(screen.getByRole('button', { name: 'BL procesados' }))
    expect(await screen.findByText('Todavía no se procesó ningún BL.')).toBeTruthy()

    uploadPdf()

    const detail = await screen.findByRole('region', { name: 'Detalle del BL' })
    expect(await within(detail).findByRole('heading', { name: 'ATL123' })).toBeTruthy()
    expect(within(detail).getByText('Empresa Ejemplo')).toBeTruthy()
    expect(within(detail).getByText('No coincide')).toBeTruthy()
    expect(within(detail).getByText('No encontrado')).toBeTruthy()
    expect(within(detail).getByText('Falta')).toBeTruthy()
    const list = screen.getByRole('region', { name: 'Lista de BL procesados' })
    expect(await within(list).findByText('ATL123')).toBeTruthy()
  })

  it('explica un fallo del servicio de lectura sin mostrar campos', async () => {
    backend.bls = [
      {
        blId: 'bl2',
        blNumber: null,
        attempts: [
          {
            id: 'a2',
            createdAt: '2026-12-01T11:00:00Z',
            status: 'ERROR',
            errorReason: 'READING_SERVICE_FAILED',
            fields: [],
          },
        ],
      },
    ]
    await renderLoaded()
    fireEvent.click(screen.getByRole('button', { name: 'BL procesados' }))
    fireEvent.click(await screen.findByRole('button', { name: 'Ver detalle' }))

    expect(await screen.findByText(/Falló el servicio de lectura/)).toBeTruthy()
    expect(screen.getByRole('heading', { name: 'BL sin número' })).toBeTruthy()
  })
})
