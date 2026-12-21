import { Link } from 'react-router-dom';
import { ArrowLeft, KanbanSquare } from 'lucide-react';

interface ModulePlaceholderPageProps {
  title: string;
  phase: 2 | 3;
  description: string;
}

export function ModulePlaceholderPage({
  title,
  phase,
  description,
}: ModulePlaceholderPageProps) {
  return (
    <div className="flex flex-1 items-center justify-center p-6">
      <div className="w-full max-w-md rounded-lg border border-border-subtle bg-surface p-7 text-center">
        <span className="inline-block rounded-md border border-border-subtle bg-app px-2.5 py-0.5 text-xs font-medium text-text-secondary">
          Planificado para Fase {phase}
        </span>
        <h1 className="mt-3 text-lg font-semibold tracking-tight">{title}</h1>
        <p className="mt-2 text-sm text-text-secondary">{description}</p>
        <div className="mt-6 flex items-center justify-center gap-2.5">
          <Link
            to="/"
            className="inline-flex items-center gap-1.5 rounded-md border border-border-subtle bg-surface px-3.5 py-2 text-sm font-medium text-text-primary transition-colors hover:bg-app"
          >
            <ArrowLeft className="h-4 w-4" />
            Inicio
          </Link>
          <Link
            to="/board"
            className="inline-flex items-center gap-1.5 rounded-md bg-accent px-3.5 py-2 text-sm font-medium text-white transition-colors hover:bg-accent-hover"
          >
            <KanbanSquare className="h-4 w-4" />
            Ir al Tablero
          </Link>
        </div>
      </div>
    </div>
  );
}
