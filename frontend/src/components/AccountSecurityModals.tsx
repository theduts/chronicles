import React, { useState, useEffect } from 'react';
import { User, Mail, Lock, LogOut, AlertTriangle } from 'lucide-react';
import ModalOverlay from './common/ModalOverlay';
import { PasswordStrengthMeter } from './common/PasswordStrengthMeter';
import { validateUsername, USERNAME_MAX_LENGTH } from '../utils/usernamePolicy';
import {
  extractAccountErrorMessage,
  useChangeEmailMutation,
  useChangePasswordMutation,
  useChangeUsernameMutation,
  useRevokeAllSessionsMutation,
} from '../hooks/useAccountSettings';

export type AccountSecurityModalKind = 'username' | 'email' | 'password' | 'revoke' | null;

interface AccountSecurityModalsProps {
  activeModal: AccountSecurityModalKind;
  onClose: () => void;
  currentUsername: string;
  currentEmail: string;
}

export default function AccountSecurityModals({
  activeModal,
  onClose,
  currentUsername,
  currentEmail,
}: AccountSecurityModalsProps) {
  const [username, setUsername] = useState(currentUsername);
  const [newEmail, setNewEmail] = useState('');
  const [confirmNewEmail, setConfirmNewEmail] = useState('');
  const [currentPassword, setCurrentPassword] = useState('');
  const [newPassword, setNewPassword] = useState('');
  const [confirmNewPassword, setConfirmNewPassword] = useState('');
  const [confirmingEmailStep, setConfirmingEmailStep] = useState(false);
  const [errorMsg, setErrorMsg] = useState<string | null>(null);

  const changeUsernameMutation = useChangeUsernameMutation();
  const changeEmailMutation = useChangeEmailMutation();
  const changePasswordMutation = useChangePasswordMutation();
  const revokeSessionsMutation = useRevokeAllSessionsMutation();

  useEffect(() => {
    setUsername(currentUsername);
    setNewEmail('');
    setConfirmNewEmail('');
    setCurrentPassword('');
    setNewPassword('');
    setConfirmNewPassword('');
    setConfirmingEmailStep(false);
    setErrorMsg(null);
  }, [activeModal, currentUsername]);

  if (!activeModal) return null;

  const isBusy =
    changeUsernameMutation.isPending ||
    changeEmailMutation.isPending ||
    changePasswordMutation.isPending ||
    revokeSessionsMutation.isPending;

  const handleUsernameSubmit = (e: React.FormEvent) => {
    e.preventDefault();
    setErrorMsg(null);
    const validationError = validateUsername(username);
    if (validationError) {
      setErrorMsg(validationError);
      return;
    }
    changeUsernameMutation.mutate(
      { username: username.trim() },
      {
        onSuccess: () => onClose(),
        onError: (err) =>
          setErrorMsg(extractAccountErrorMessage(err, 'Não foi possível alterar o nome de usuário.')),
      }
    );
  };

  const handleEmailPrepare = (e: React.FormEvent) => {
    e.preventDefault();
    setErrorMsg(null);
    const trimmedEmail = newEmail.trim().toLowerCase();
    const trimmedConfirm = confirmNewEmail.trim().toLowerCase();

    if (!currentPassword) {
      setErrorMsg('Informe sua senha atual.');
      return;
    }
    if (!trimmedEmail || !trimmedEmail.includes('@')) {
      setErrorMsg('Informe um endereço de e-mail válido.');
      return;
    }
    if (trimmedEmail === currentEmail.trim().toLowerCase()) {
      setErrorMsg('O novo e-mail deve ser diferente do e-mail atual.');
      return;
    }
    if (trimmedEmail !== trimmedConfirm) {
      setErrorMsg('A confirmação de e-mail não confere.');
      return;
    }
    setConfirmingEmailStep(true);
  };

  const handleEmailConfirm = () => {
    setErrorMsg(null);
    changeEmailMutation.mutate(
      { currentPassword, newEmail: newEmail.trim() },
      {
        onSuccess: () => onClose(),
        onError: (err) => {
          setConfirmingEmailStep(false);
          setErrorMsg(extractAccountErrorMessage(err, 'Não foi possível alterar o e-mail.'));
        },
      }
    );
  };

  const handlePasswordSubmit = (e: React.FormEvent) => {
    e.preventDefault();
    setErrorMsg(null);
    if (!currentPassword) {
      setErrorMsg('Informe sua senha atual.');
      return;
    }
    if (newPassword.length < 8) {
      setErrorMsg('A nova senha deve ter no mínimo 8 caracteres.');
      return;
    }
    if (newPassword !== confirmNewPassword) {
      setErrorMsg('A confirmação da nova senha não confere.');
      return;
    }
    if (newPassword === currentPassword) {
      setErrorMsg('A nova senha deve ser diferente da senha atual.');
      return;
    }
    changePasswordMutation.mutate(
      { currentPassword, newPassword },
      {
        onSuccess: () => onClose(),
        onError: (err) =>
          setErrorMsg(extractAccountErrorMessage(err, 'Não foi possível alterar a senha.')),
      }
    );
  };

  const handleRevokeSubmit = (e: React.FormEvent) => {
    e.preventDefault();
    setErrorMsg(null);
    if (!currentPassword) {
      setErrorMsg('Informe sua senha atual para confirmar.');
      return;
    }
    revokeSessionsMutation.mutate(
      { currentPassword },
      {
        onSuccess: () => onClose(),
        onError: (err) =>
          setErrorMsg(extractAccountErrorMessage(err, 'Não foi possível encerrar as outras sessões.')),
      }
    );
  };

  return (
    <ModalOverlay className="fixed inset-0 bg-black/60 backdrop-blur-sm z-[600] flex items-center justify-center p-4 overflow-y-auto font-sans">
      <div className="bg-surface-container border border-outline-variant max-w-md w-full p-5 sm:p-6 shadow-2xl relative space-y-5">
        {activeModal === 'username' && (
          <>
            <div>
              <h3 className="font-serif text-xl text-primary font-bold uppercase tracking-wider">
                Alterar Nome de Usuário
              </h3>
              <p className="font-sans text-xs text-on-surface-variant mt-1 pb-2 border-b border-outline-variant/20">
                Use de 3 a 30 caracteres (sem @). O nome antigo ficará disponível imediatamente.
              </p>
            </div>

            {errorMsg && (
              <div className="bg-error/15 border border-error/50 text-error px-3 py-2.5 text-xs font-sans">
                {errorMsg}
              </div>
            )}

            <form onSubmit={handleUsernameSubmit} className="space-y-4">
              <div className="flex flex-col gap-1.5">
                <label className="font-sans text-micro font-bold text-outline uppercase tracking-widest" htmlFor="acct-username">
                  Novo Nome de Usuário
                </label>
                <div className="relative border-b border-outline-variant focus-within:border-primary transition-colors py-1.5 flex items-center gap-2">
                  <User className="w-4 h-4 text-outline-variant shrink-0" />
                  <input
                    id="acct-username"
                    type="text"
                    required
                    maxLength={USERNAME_MAX_LENGTH}
                    value={username}
                    onChange={(e) => setUsername(e.target.value)}
                    className="w-full bg-transparent border-none text-on-surface text-sm p-0 focus:ring-0 outline-none"
                    placeholder="Seu novo nome de usuário"
                  />
                </div>
              </div>

              <div className="flex gap-3 justify-end pt-2">
                <button
                  type="button"
                  disabled={isBusy}
                  onClick={onClose}
                  className="px-4 py-2 border border-outline text-on-surface text-micro uppercase font-sans font-bold tracking-wider hover:bg-surface-container-high cursor-pointer disabled:opacity-50"
                >
                  Cancelar
                </button>
                <button
                  type="submit"
                  disabled={isBusy}
                  className="px-4 py-2 bg-primary text-on-primary text-micro uppercase font-sans font-bold tracking-wider hover:bg-primary-container hover:text-on-primary-container transition-colors cursor-pointer disabled:opacity-50"
                >
                  {isBusy ? 'Salvando...' : 'Salvar Nome'}
                </button>
              </div>
            </form>
          </>
        )}

        {activeModal === 'email' && !confirmingEmailStep && (
          <>
            <div>
              <h3 className="font-serif text-xl text-primary font-bold uppercase tracking-wider">
                Alterar E-mail
              </h3>
              <p className="font-sans text-xs text-on-surface-variant mt-1 pb-2 border-b border-outline-variant/20">
                Exige sua senha atual. Ao confirmar, todas as outras sessões abertas serão encerradas.
              </p>
            </div>

            {errorMsg && (
              <div className="bg-error/15 border border-error/50 text-error px-3 py-2.5 text-xs font-sans">
                {errorMsg}
              </div>
            )}

            <form onSubmit={handleEmailPrepare} className="space-y-4">
              <div className="flex flex-col gap-1.5">
                <label className="font-sans text-micro font-bold text-outline uppercase tracking-widest" htmlFor="acct-email-pwd">
                  Senha Atual
                </label>
                <div className="relative border-b border-outline-variant focus-within:border-primary transition-colors py-1.5 flex items-center gap-2">
                  <Lock className="w-4 h-4 text-outline-variant shrink-0" />
                  <input
                    id="acct-email-pwd"
                    type="password"
                    required
                    autoComplete="current-password"
                    value={currentPassword}
                    onChange={(e) => setCurrentPassword(e.target.value)}
                    className="w-full bg-transparent border-none text-on-surface text-sm p-0 focus:ring-0 outline-none"
                    placeholder="Digite sua senha atual"
                  />
                </div>
              </div>

              <div className="flex flex-col gap-1.5">
                <label className="font-sans text-micro font-bold text-outline uppercase tracking-widest" htmlFor="acct-email-new">
                  Novo E-mail
                </label>
                <div className="relative border-b border-outline-variant focus-within:border-primary transition-colors py-1.5 flex items-center gap-2">
                  <Mail className="w-4 h-4 text-outline-variant shrink-0" />
                  <input
                    id="acct-email-new"
                    type="email"
                    required
                    autoCapitalize="none"
                    autoCorrect="off"
                    spellCheck={false}
                    autoComplete="email"
                    value={newEmail}
                    onChange={(e) => setNewEmail(e.target.value)}
                    className="w-full bg-transparent border-none text-on-surface text-sm p-0 focus:ring-0 outline-none"
                    placeholder="novo@dominio.com"
                  />
                </div>
              </div>

              <div className="flex flex-col gap-1.5">
                <label className="font-sans text-micro font-bold text-outline uppercase tracking-widest" htmlFor="acct-email-confirm">
                  Confirmar Novo E-mail
                </label>
                <div className="relative border-b border-outline-variant focus-within:border-primary transition-colors py-1.5 flex items-center gap-2">
                  <Mail className="w-4 h-4 text-outline-variant shrink-0" />
                  <input
                    id="acct-email-confirm"
                    type="email"
                    required
                    autoCapitalize="none"
                    autoCorrect="off"
                    spellCheck={false}
                    autoComplete="email"
                    value={confirmNewEmail}
                    onChange={(e) => setConfirmNewEmail(e.target.value)}
                    className="w-full bg-transparent border-none text-on-surface text-sm p-0 focus:ring-0 outline-none"
                    placeholder="Repita o novo e-mail"
                  />
                </div>
              </div>

              <div className="flex gap-3 justify-end pt-2">
                <button
                  type="button"
                  disabled={isBusy}
                  onClick={onClose}
                  className="px-4 py-2 border border-outline text-on-surface text-micro uppercase font-sans font-bold tracking-wider hover:bg-surface-container-high cursor-pointer disabled:opacity-50"
                >
                  Cancelar
                </button>
                <button
                  type="submit"
                  disabled={isBusy}
                  className="px-4 py-2 bg-primary text-on-primary text-micro uppercase font-sans font-bold tracking-wider hover:bg-primary-container hover:text-on-primary-container transition-colors cursor-pointer disabled:opacity-50"
                >
                  Continuar
                </button>
              </div>
            </form>
          </>
        )}

        {activeModal === 'email' && confirmingEmailStep && (
          <div className="text-center space-y-4">
            <div className="w-12 h-12 bg-primary-container border border-primary text-primary mx-auto flex items-center justify-center rounded-full">
              <AlertTriangle className="w-6 h-6" />
            </div>
            <h4 className="font-serif text-lg text-on-surface font-bold uppercase tracking-wider">
              Confirmar Novo E-mail
            </h4>
            <p className="font-sans text-xs text-on-surface-variant leading-relaxed">
              Confira com atenção antes de salvar. Seu novo e-mail de login será:
            </p>
            <p className="font-mono text-xs text-on-surface bg-background border border-outline-variant/40 px-3 py-2 break-all">
              {newEmail.trim().toLowerCase()}
            </p>
            <div className="flex gap-3 justify-center pt-2">
              <button
                type="button"
                disabled={isBusy}
                onClick={() => setConfirmingEmailStep(false)}
                className="px-4 py-2 border border-outline text-on-surface text-micro uppercase font-sans font-bold tracking-wider hover:bg-surface-container-high cursor-pointer disabled:opacity-50"
              >
                Voltar
              </button>
              <button
                type="button"
                disabled={isBusy}
                onClick={handleEmailConfirm}
                className="px-5 py-2 bg-primary text-on-primary text-micro uppercase font-sans font-bold tracking-wider hover:bg-primary-container hover:text-on-primary-container transition-colors cursor-pointer disabled:opacity-50"
              >
                {isBusy ? 'Salvando...' : 'Confirmar Troca'}
              </button>
            </div>
          </div>
        )}

        {activeModal === 'password' && (
          <>
            <div>
              <h3 className="font-serif text-xl text-primary font-bold uppercase tracking-wider">
                Alterar Senha
              </h3>
              <p className="font-sans text-xs text-on-surface-variant mt-1 pb-2 border-b border-outline-variant/20">
                Use ao menos 8 caracteres. Ao alterar a senha, todas as outras sessões abertas serão encerradas.
              </p>
            </div>

            {errorMsg && (
              <div className="bg-error/15 border border-error/50 text-error px-3 py-2.5 text-xs font-sans">
                {errorMsg}
              </div>
            )}

            <form onSubmit={handlePasswordSubmit} className="space-y-4">
              <div className="flex flex-col gap-1.5">
                <label className="font-sans text-micro font-bold text-outline uppercase tracking-widest" htmlFor="acct-pwd-current">
                  Senha Atual
                </label>
                <div className="relative border-b border-outline-variant focus-within:border-primary transition-colors py-1.5 flex items-center gap-2">
                  <Lock className="w-4 h-4 text-outline-variant shrink-0" />
                  <input
                    id="acct-pwd-current"
                    type="password"
                    required
                    autoComplete="current-password"
                    value={currentPassword}
                    onChange={(e) => setCurrentPassword(e.target.value)}
                    className="w-full bg-transparent border-none text-on-surface text-sm p-0 focus:ring-0 outline-none"
                    placeholder="Digite sua senha atual"
                  />
                </div>
              </div>

              <div className="flex flex-col gap-1.5">
                <label className="font-sans text-micro font-bold text-outline uppercase tracking-widest" htmlFor="acct-pwd-new">
                  Nova Senha
                </label>
                <div className="relative border-b border-outline-variant focus-within:border-primary transition-colors py-1.5 flex items-center gap-2">
                  <Lock className="w-4 h-4 text-outline-variant shrink-0" />
                  <input
                    id="acct-pwd-new"
                    type="password"
                    required
                    minLength={8}
                    autoComplete="new-password"
                    value={newPassword}
                    onChange={(e) => setNewPassword(e.target.value)}
                    className="w-full bg-transparent border-none text-on-surface text-sm p-0 focus:ring-0 outline-none"
                    placeholder="Mínimo de 8 caracteres"
                  />
                </div>
                <PasswordStrengthMeter password={newPassword} />
              </div>

              <div className="flex flex-col gap-1.5">
                <label className="font-sans text-micro font-bold text-outline uppercase tracking-widest" htmlFor="acct-pwd-confirm">
                  Confirmar Nova Senha
                </label>
                <div className="relative border-b border-outline-variant focus-within:border-primary transition-colors py-1.5 flex items-center gap-2">
                  <Lock className="w-4 h-4 text-outline-variant shrink-0" />
                  <input
                    id="acct-pwd-confirm"
                    type="password"
                    required
                    minLength={8}
                    autoComplete="new-password"
                    value={confirmNewPassword}
                    onChange={(e) => setConfirmNewPassword(e.target.value)}
                    className="w-full bg-transparent border-none text-on-surface text-sm p-0 focus:ring-0 outline-none"
                    placeholder="Repita a nova senha"
                  />
                </div>
              </div>

              <div className="flex gap-3 justify-end pt-2">
                <button
                  type="button"
                  disabled={isBusy}
                  onClick={onClose}
                  className="px-4 py-2 border border-outline text-on-surface text-micro uppercase font-sans font-bold tracking-wider hover:bg-surface-container-high cursor-pointer disabled:opacity-50"
                >
                  Cancelar
                </button>
                <button
                  type="submit"
                  disabled={isBusy}
                  className="px-4 py-2 bg-primary text-on-primary text-micro uppercase font-sans font-bold tracking-wider hover:bg-primary-container hover:text-on-primary-container transition-colors cursor-pointer disabled:opacity-50"
                >
                  {isBusy ? 'Salvando...' : 'Atualizar Senha'}
                </button>
              </div>
            </form>
          </>
        )}

        {activeModal === 'revoke' && (
          <>
            <div>
              <h3 className="font-serif text-xl text-primary font-bold uppercase tracking-wider flex items-center gap-2">
                <LogOut className="w-5 h-5" />
                Sair de Todos os Dispositivos
              </h3>
              <p className="font-sans text-xs text-on-surface-variant mt-1 pb-2 border-b border-outline-variant/20">
                Encerra todas as sessões abertas em outros navegadores ou celulares. Esta aba permanecerá conectada.
              </p>
            </div>

            {errorMsg && (
              <div className="bg-error/15 border border-error/50 text-error px-3 py-2.5 text-xs font-sans">
                {errorMsg}
              </div>
            )}

            <form onSubmit={handleRevokeSubmit} className="space-y-4">
              <div className="flex flex-col gap-1.5">
                <label className="font-sans text-micro font-bold text-outline uppercase tracking-widest" htmlFor="acct-revoke-pwd">
                  Senha Atual
                </label>
                <div className="relative border-b border-outline-variant focus-within:border-primary transition-colors py-1.5 flex items-center gap-2">
                  <Lock className="w-4 h-4 text-outline-variant shrink-0" />
                  <input
                    id="acct-revoke-pwd"
                    type="password"
                    required
                    autoComplete="current-password"
                    value={currentPassword}
                    onChange={(e) => setCurrentPassword(e.target.value)}
                    className="w-full bg-transparent border-none text-on-surface text-sm p-0 focus:ring-0 outline-none"
                    placeholder="Confirme sua senha atual"
                  />
                </div>
              </div>

              <div className="flex gap-3 justify-end pt-2">
                <button
                  type="button"
                  disabled={isBusy}
                  onClick={onClose}
                  className="px-4 py-2 border border-outline text-on-surface text-micro uppercase font-sans font-bold tracking-wider hover:bg-surface-container-high cursor-pointer disabled:opacity-50"
                >
                  Cancelar
                </button>
                <button
                  type="submit"
                  disabled={isBusy}
                  className="px-4 py-2 bg-primary text-on-primary text-micro uppercase font-sans font-bold tracking-wider hover:bg-primary-container hover:text-on-primary-container transition-colors cursor-pointer disabled:opacity-50"
                >
                  {isBusy ? 'Encerrando...' : 'Encerrar Sessões'}
                </button>
              </div>
            </form>
          </>
        )}
      </div>
    </ModalOverlay>
  );
}
