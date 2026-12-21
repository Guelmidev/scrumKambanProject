import { useEffect } from 'react';
import { useNavigate } from 'react-router-dom';
import { Loader2 } from 'lucide-react';
import { useAuth } from '../context/AuthContext';

export function AuthCallbackPage() {
  const { refreshUser } = useAuth();
  const navigate = useNavigate();

  useEffect(() => {
    let active = true;
    refreshUser().then((profile) => {
      if (!active) return;
      if (profile) {
        navigate('/', { replace: true });
      } else {
        navigate('/login', { replace: true });
      }
    });
    return () => {
      active = false;
    };
  }, [refreshUser, navigate]);

  return (
    <div className="min-h-screen bg-app text-text-primary flex items-center justify-center p-6">
      <div className="flex items-center gap-2.5 rounded-lg border border-border-subtle bg-surface px-5 py-4 text-sm text-text-secondary">
        <Loader2 className="h-4 w-4 animate-spin text-accent" />
        <span>Completando autenticación con Google…</span>
      </div>
    </div>
  );
}
