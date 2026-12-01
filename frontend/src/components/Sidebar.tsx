import {
  Anchor,
  ChevronDown,
  CircleHelp,
  FileCheck2,
  Layers2,
  Settings2,
  Ship,
} from 'lucide-react'
import type { View } from '../types'

type Props = { view: View; onNavigate: (view: View) => void }

export function Sidebar({ view, onNavigate }: Props) {
  return (
    <aside className="sidebar">
      <div className="brand">
        <span className="brand-mark">
          <Anchor size={20} strokeWidth={2.2} />
        </span>
        <span>
          <strong>BL Validator</strong>
          <small>Gestión documental</small>
        </span>
      </div>
      <div className="workspace">
        <span className="workspace-icon">E</span>
        <span className="workspace-copy">
          <strong>Espacio de trabajo</strong>
          <small>Empresa demo</small>
        </span>
        <ChevronDown size={16} />
      </div>
      <div className="nav-heading">TRABAJO</div>
      <nav aria-label="Navegación principal" className="navigation">
        <button
          className={`nav-item ${view === 'processed' ? 'active' : ''}`}
          aria-current={view === 'processed' ? 'page' : undefined}
          onClick={() => onNavigate('processed')}
        >
          <FileCheck2 size={18} />
          <span>BL procesados</span>
        </button>
        <div className="nav-heading nav-heading-inner">CONFIGURACIÓN</div>
        <button
          className={`nav-item ${view === 'templates' ? 'active' : ''}`}
          aria-current={view === 'templates' ? 'page' : undefined}
          onClick={() => onNavigate('templates')}
        >
          <Layers2 size={18} />
          <span>Plantillas</span>
        </button>
        <button
          className={`nav-item ${view === 'carriers' ? 'active' : ''}`}
          aria-current={view === 'carriers' ? 'page' : undefined}
          onClick={() => onNavigate('carriers')}
        >
          <Ship size={18} />
          <span>Navieras</span>
        </button>
        <button className="nav-item nav-disabled" disabled>
          <Settings2 size={18} />
          <span>Configuración</span>
          <span className="soon">Próximamente</span>
        </button>
      </nav>
      <div className="sidebar-bottom">
        <div className="help-icon">
          <CircleHelp size={17} />
        </div>
        <div>
          <strong>Una base para tu equipo</strong>
          <span>
            Configurá las instrucciones que necesitás para revisar cada BL.
          </span>
        </div>
      </div>
    </aside>
  )
}
