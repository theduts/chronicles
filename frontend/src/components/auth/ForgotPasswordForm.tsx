import React, { useState } from 'react';
import { useMutation } from '@tanstack/react-query';
import { requestPasswordReset } from '../../services/api/passwordReset';

interface ForgotPasswordFormProps {
  onBackToLogin: () => void;
}

/** Pedido de redefinição de senha. A confirmação é sempre a mesma, exista a conta ou não. */
export default function ForgotPasswordForm({ onBackToLogin }: ForgotPasswordFormProps) {
  const [identifier, setIdentifier] = useState('');
  const [errorMessage, setErrorMessage] = useState<string | null>(null);
  const [confirmation, setConfirmation] = useState<string | null>(null);

  const requestMutation = useMutation({
    mutationFn: (value: string) => requestPasswordReset(value),
    onSuccess: (message) => {
      setErrorMessage(null);
      setConfirmation(message);
    },
    onError: (error: any) => {
      if (error.response?.status === 429) {
        // O toast com a contagem regressiva do interceptor é a mensagem oficial: sem banner que a contradiga
        setErrorMessage(null);
        return;
      }
      setErrorMessage(
        error.response?.data?.detail ||
          error.response?.data?.message ||
          'Não foi possível enviar o pedido agora. Tente novamente em instantes.'
      );
    },
  });

  const handleSubmit = (e: React.FormEvent) => {
    e.preventDefault();
    setErrorMessage(null);
    const value = identifier.trim();
    if (!value) {
      setErrorMessage('Informe seu e-mail ou nome de usuário.');
      return;
    }
    requestMutation.mutate(value);
  };

  if (confirmation) {
    return (
      <div className="space-y-6">
        <div
          role="status"
          className="border border-outline-variant bg-surface-container px-4 py-4 rounded font-sans text-sm text-on-surface space-y-3"
        >
          <p className="font-bold">Pedido recebido.</p>
          <p className="text-on-surface-variant">{confirmation}</p>
          <p className="text-on-surface-variant text-xs">
            O link vale por 30 minutos e só pode ser usado uma vez. Se não encontrar o e-mail, confira a caixa de spam.
          </p>
        </div>
        <button
          type="button"
          onClick={onBackToLogin}
          className="w-full bg-primary text-on-primary hover:bg-primary-container hover:text-on-primary-container font-sans text-xs font-bold py-4 tracking-[0.2em] transition-all active:scale-[0.98] cursor-pointer border border-transparent"
        >
          VOLTAR AO LOGIN
        </button>
        <button
          type="button"
          onClick={() => {
            setConfirmation(null);
            setIdentifier('');
          }}
          className="w-full font-sans text-micro font-bold text-outline hover:text-primary transition-colors uppercase tracking-wider bg-transparent border-none cursor-pointer"
        >
          Usar outro e-mail ou usuário
        </button>
      </div>
    );
  }

  return (
    <>
      {errorMessage && (
        <div className="bg-red-900/40 border border-primary text-red-200 px-4 py-3 text-xs rounded font-sans tracking-wider">
          {errorMessage}
        </div>
      )}

      <form onSubmit={handleSubmit} className="space-y-6">
        <p className="font-sans text-xs text-on-surface-variant">
          Informe seu e-mail ou nome de usuário. Enviaremos um link para você escolher uma nova senha.
        </p>

        <div className="flex flex-col gap-2">
          <label className="font-sans text-micro font-bold text-on-surface-variant uppercase tracking-widest" htmlFor="forgot-identifier">
            Usuário ou Email
          </label>
          <div className="relative group border-b border-outline-variant hover:border-primary transition-all duration-300">
            <input
              id="forgot-identifier"
              type="text"
              required
              autoCapitalize="none"
              autoCorrect="off"
              spellCheck={false}
              autoComplete="username"
              placeholder="Seu usuário ou email"
              value={identifier}
              onChange={(e) => setIdentifier(e.target.value)}
              className="w-full bg-transparent border-none text-on-surface text-base py-3.5 pr-10 focus:ring-0 outline-none"
            />
            <span className="material-symbols-outlined absolute right-2 top-4 text-outline-variant group-focus-within:text-primary transition-colors text-lg">
              mail
            </span>
          </div>
        </div>

        <button
          type="submit"
          disabled={requestMutation.isPending}
          className="w-full bg-primary text-on-primary hover:bg-primary-container hover:text-on-primary-container font-sans text-xs font-bold py-4 tracking-[0.2em] transition-all active:scale-[0.98] cursor-pointer border border-transparent disabled:opacity-50"
        >
          {requestMutation.isPending ? 'ENVIANDO...' : 'ENVIAR LINK »'}
        </button>
      </form>
    </>
  );
}
