import React, { useEffect, useState } from 'react';
import { useMutation } from '@tanstack/react-query';
import { confirmPasswordReset } from '../services/api/passwordReset';
import { readResetToken, stripResetTokenFromUrl } from '../utils/passwordResetLink';
import AuthShell from './auth/AuthShell';
import { PasswordStrengthMeter } from './common/PasswordStrengthMeter';

interface ResetPasswordViewProps {
  /** Senha redefinida: o pai encerra qualquer sessão antiga e leva ao login com o aviso de sucesso. */
  onSuccess: () => void;
  /** Link inválido ou expirado: leva ao pedido de um novo link. */
  onRequestNewLink: () => void;
  onBackToLogin: () => void;
}

/** Tela aberta pelo link do e-mail (`/redefinir-senha#token=...`). */
export default function ResetPasswordView({ onSuccess, onRequestNewLink, onBackToLogin }: ResetPasswordViewProps) {
  // Lê o token uma única vez e já o tira da barra de endereço (histórico e compartilhamento de tela)
  const [token] = useState(() => readResetToken(window.location.hash));
  const [linkInvalid, setLinkInvalid] = useState(token === null);
  const [password, setPassword] = useState('');
  const [confirmPassword, setConfirmPassword] = useState('');
  const [showPassword, setShowPassword] = useState(false);
  const [errorMessage, setErrorMessage] = useState<string | null>(null);

  useEffect(() => {
    stripResetTokenFromUrl();
  }, []);

  const resetMutation = useMutation({
    mutationFn: (payload: { token: string; newPassword: string }) =>
      confirmPasswordReset(payload.token, payload.newPassword),
    onSuccess: () => {
      onSuccess();
    },
    onError: (error: any) => {
      const status = error.response?.status;
      if (status === 410) {
        setLinkInvalid(true);
        return;
      }
      if (status === 429) {
        // O toast com a contagem regressiva do interceptor é a mensagem oficial
        setErrorMessage(null);
        return;
      }
      setErrorMessage(
        error.response?.data?.detail ||
          error.response?.data?.message ||
          'Não foi possível redefinir a senha. Tente novamente.'
      );
    },
  });

  const handleSubmit = (e: React.FormEvent) => {
    e.preventDefault();
    setErrorMessage(null);
    if (!token) {
      setLinkInvalid(true);
      return;
    }
    if (password.length < 8) {
      setErrorMessage('A senha deve ter no mínimo 8 caracteres.');
      return;
    }
    if (password !== confirmPassword) {
      setErrorMessage('As senhas digitadas não conferem.');
      return;
    }
    resetMutation.mutate({ token, newPassword: password });
  };

  if (linkInvalid) {
    return (
      <AuthShell>
        <div className="space-y-6">
          <div
            role="alert"
            className="bg-red-900/40 border border-primary text-red-200 px-4 py-4 rounded font-sans text-sm space-y-2"
          >
            <p className="font-bold">Link inválido ou expirado.</p>
            <p className="text-xs">
              O link vale por 30 minutos e só pode ser usado uma vez. Pedir um novo link cancela os anteriores.
            </p>
          </div>
          <button
            type="button"
            onClick={onRequestNewLink}
            className="w-full bg-primary text-on-primary hover:bg-primary-container hover:text-on-primary-container font-sans text-xs font-bold py-4 tracking-[0.2em] transition-all active:scale-[0.98] cursor-pointer border border-transparent"
          >
            PEDIR NOVO LINK
          </button>
          <button
            type="button"
            onClick={onBackToLogin}
            className="w-full font-sans text-micro font-bold text-outline hover:text-primary transition-colors uppercase tracking-wider bg-transparent border-none cursor-pointer"
          >
            Voltar ao login
          </button>
        </div>
      </AuthShell>
    );
  }

  return (
    <AuthShell>
      {errorMessage && (
        <div className="bg-red-900/40 border border-primary text-red-200 px-4 py-3 text-xs rounded font-sans tracking-wider">
          {errorMessage}
        </div>
      )}

      <form onSubmit={handleSubmit} className="space-y-6">
        <p className="font-sans text-xs text-on-surface-variant">
          Escolha uma nova senha. Ao salvar, todos os dispositivos conectados à sua conta serão desconectados.
        </p>

        <div className="flex flex-col gap-2">
          <label className="font-sans text-micro font-bold text-on-surface-variant uppercase tracking-widest" htmlFor="reset-password">
            Nova senha
          </label>
          <div className="relative group border-b border-outline-variant hover:border-primary transition-all duration-300">
            <input
              id="reset-password"
              type={showPassword ? 'text' : 'password'}
              required
              minLength={8}
              autoComplete="new-password"
              placeholder="Mínimo de 8 caracteres"
              value={password}
              onChange={(e) => setPassword(e.target.value)}
              className="w-full bg-transparent border-none text-on-surface text-base py-3.5 pr-10 focus:ring-0 outline-none"
            />
            <button
              type="button"
              onClick={() => setShowPassword(!showPassword)}
              className="material-symbols-outlined absolute right-2 top-4 text-outline-variant hover:text-primary transition-colors text-lg cursor-pointer bg-transparent border-none"
            >
              {showPassword ? 'visibility' : 'lock'}
            </button>
          </div>
          <PasswordStrengthMeter password={password} />
        </div>

        <div className="flex flex-col gap-2">
          <label className="font-sans text-micro font-bold text-on-surface-variant uppercase tracking-widest" htmlFor="reset-confirm-password">
            Confirmar nova senha
          </label>
          <div className="relative group border-b border-outline-variant hover:border-primary transition-all duration-300">
            <input
              id="reset-confirm-password"
              type={showPassword ? 'text' : 'password'}
              required
              minLength={8}
              autoComplete="new-password"
              placeholder="Repita a senha"
              value={confirmPassword}
              onChange={(e) => setConfirmPassword(e.target.value)}
              className="w-full bg-transparent border-none text-on-surface text-base py-3.5 pr-10 focus:ring-0 outline-none"
            />
            <span className="material-symbols-outlined absolute right-2 top-4 text-outline-variant group-focus-within:text-primary transition-colors text-lg">
              lock
            </span>
          </div>
        </div>

        <button
          type="submit"
          disabled={resetMutation.isPending}
          className="w-full bg-primary text-on-primary hover:bg-primary-container hover:text-on-primary-container font-sans text-xs font-bold py-4 tracking-[0.2em] transition-all active:scale-[0.98] cursor-pointer border border-transparent disabled:opacity-50"
        >
          {resetMutation.isPending ? 'SALVANDO...' : 'REDEFINIR SENHA »'}
        </button>
      </form>

      <div className="pt-6 border-t border-outline-variant/30 text-center">
        <button
          type="button"
          onClick={onBackToLogin}
          className="font-sans text-micro font-bold text-outline hover:text-primary transition-colors uppercase tracking-wider bg-transparent border-none cursor-pointer"
        >
          Voltar ao login
        </button>
      </div>
    </AuthShell>
  );
}
