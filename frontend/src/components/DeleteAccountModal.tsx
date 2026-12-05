import React, { useEffect, useRef, useState } from 'react';
import {
  AlertTriangle,
  ChevronDown,
  ChevronUp,
  Eye,
  EyeOff,
  Loader2,
  Lock,
  Mail,
  RefreshCw,
  Trash2,
  Users,
  X,
} from 'lucide-react';
import ModalOverlay from './common/ModalOverlay';
import {
  AccountDeletionCampaignItem,
  useAccountDeletionSummary,
  useDeleteAccountMutation,
} from '../hooks/useAccountDeletion';
import {
  doesConfirmationEmailMatch,
  extractDeleteErrorMessage,
  formatExistenceDuration,
} from '../utils/accountDeletion';

interface DeleteAccountModalProps {
  isOpen: boolean;
  onClose: () => void;
  userEmail: string;
  onDeleted: () => void;
}

const INITIAL_COOLDOWN_SECONDS = 5;

export default function DeleteAccountModal({
  isOpen,
  onClose,
  userEmail,
  onDeleted,
}: DeleteAccountModalProps) {
  const [confirmationEmail, setConfirmationEmail] = useState('');
  const [password, setPassword] = useState('');
  const [showPassword, setShowPassword] = useState(false);
  const [cooldown, setCooldown] = useState(INITIAL_COOLDOWN_SECONDS);
  const [errorMessage, setErrorMessage] = useState<string | null>(null);
  const [expandedCampaigns, setExpandedCampaigns] = useState<Record<string, boolean>>({});

  const cancelButtonRef = useRef<HTMLButtonElement>(null);

  const {
    data: summary,
    isLoading: isLoadingSummary,
    isError: isSummaryError,
    refetch: refetchSummary,
  } = useAccountDeletionSummary(isOpen);

  const deleteMutation = useDeleteAccountMutation();

  useEffect(() => {
    if (!isOpen) return;

    setConfirmationEmail('');
    setPassword('');
    setShowPassword(false);
    setErrorMessage(null);
    setCooldown(INITIAL_COOLDOWN_SECONDS);
    setExpandedCampaigns({});

    const focusTimer = window.setTimeout(() => {
      cancelButtonRef.current?.focus();
    }, 50);

    const interval = window.setInterval(() => {
      setCooldown((prev) => (prev > 0 ? prev - 1 : 0));
    }, 1000);

    return () => {
      window.clearTimeout(focusTimer);
      window.clearInterval(interval);
    };
  }, [isOpen]);

  useEffect(() => {
    if (!isOpen) return;
    const handleKeyDown = (e: KeyboardEvent) => {
      if (e.key === 'Escape' && !deleteMutation.isPending) {
        e.stopPropagation();
        onClose();
      }
    };
    window.addEventListener('keydown', handleKeyDown);
    return () => window.removeEventListener('keydown', handleKeyDown);
  }, [isOpen, deleteMutation.isPending, onClose]);

  useEffect(() => {
    if (summary && summary.campaigns.length === 1) {
      setExpandedCampaigns({ [summary.campaigns[0].id]: true });
    }
  }, [summary]);

  if (!isOpen) return null;

  const targetEmail = summary?.email || userEmail;
  const emailMatches = doesConfirmationEmailMatch(confirmationEmail, targetEmail);

  const canSubmit =
    !isLoadingSummary &&
    !isSummaryError &&
    emailMatches &&
    password.length > 0 &&
    cooldown === 0 &&
    !deleteMutation.isPending;

  const toggleCampaign = (campaignId: string) => {
    setExpandedCampaigns((prev) => ({ ...prev, [campaignId]: !prev[campaignId] }));
  };

  const handleSubmit = (e: React.FormEvent) => {
    e.preventDefault();
    if (!canSubmit) return;

    setErrorMessage(null);
    deleteMutation.mutate(
      {
        password,
        confirmationEmail: confirmationEmail.trim(),
      },
      {
        onSuccess: () => {
          onDeleted();
        },
        onError: (err) => {
          setErrorMessage(extractDeleteErrorMessage(err));
        },
      }
    );
  };

  const renderCampaignDetails = (campaign: AccountDeletionCampaignItem) => {
    const items = [
      { label: 'Crônicas', value: campaign.chroniclesCount },
      { label: 'Fotos na Galeria', value: campaign.galleryCount },
      { label: 'Personas', value: campaign.personasCount },
      { label: 'Deidades', value: campaign.deitiesCount },
      { label: 'Locais', value: campaign.locationsCount },
      { label: 'Mapas', value: campaign.mapsCount },
      { label: 'Facções', value: campaign.factionsCount },
      { label: 'NPCs', value: campaign.npcsCount },
      { label: 'Bestas', value: campaign.customBeastsCount },
      { label: 'Contratos', value: campaign.contractsCount },
    ];

    return (
      <div className="pt-3 mt-3 border-t border-outline-variant/25 space-y-2.5">
        {campaign.linkedPlayersCount > 0 && (
          <div className="flex items-center gap-2 bg-error/10 border border-error/30 px-2.5 py-1.5 text-caption text-on-surface">
            <Users className="w-3.5 h-3.5 text-error shrink-0" />
            <span>
              <strong className="font-mono">{campaign.linkedPlayersCount}</strong>{' '}
              {campaign.linkedPlayersCount === 1
                ? 'jogador vinculado será desconectado desta campanha.'
                : 'jogadores vinculados serão desconectados desta campanha.'}
            </span>
          </div>
        )}
        <div className="grid grid-cols-2 sm:grid-cols-3 gap-2">
          {items.map((item) => (
            <div
              key={item.label}
              className="bg-background/70 border border-outline-variant/25 px-2.5 py-1.5 flex items-center justify-between gap-2"
            >
              <span className="font-sans text-micro text-on-surface-variant truncate">{item.label}</span>
              <span className="font-mono text-xs font-bold text-on-surface">{item.value}</span>
            </div>
          ))}
        </div>
      </div>
    );
  };

  return (
    <ModalOverlay className="fixed inset-0 bg-black/75 backdrop-blur-sm z-[650] flex items-center justify-center p-3 sm:p-4 font-sans">
      <div
        role="dialog"
        aria-modal="true"
        aria-labelledby="delete-account-title"
        className="bg-surface-container border-2 border-error/60 max-w-2xl w-full max-h-[92vh] flex flex-col shadow-2xl overflow-hidden"
      >
        {/* Header */}
        <div className="flex items-start justify-between gap-3 p-4 sm:p-6 border-b border-error/30 bg-error/5 shrink-0">
          <div className="flex items-start gap-3 min-w-0">
            <AlertTriangle className="w-5 h-5 text-error shrink-0 mt-0.5" />
            <div className="min-w-0">
              <h3
                id="delete-account-title"
                className="font-serif text-lg sm:text-xl text-on-surface font-bold uppercase tracking-wider"
              >
                Remover Conta Permanentemente
              </h3>
              <p className="font-sans text-caption text-on-surface-variant mt-1">
                Esta ação é irreversível. Todos os registros abaixo serão excluídos definitivamente.
              </p>
            </div>
          </div>
          <button
            type="button"
            onClick={onClose}
            disabled={deleteMutation.isPending}
            className="shrink-0 text-on-surface-variant hover:text-on-surface transition-colors p-1 -mr-1 cursor-pointer disabled:opacity-40"
            aria-label="Fechar"
          >
            <X className="w-5 h-5" />
          </button>
        </div>

        {/* Scrollable Body */}
        <form onSubmit={handleSubmit} className="flex flex-col flex-1 min-h-0">
          <div className="flex-1 min-h-0 overflow-y-auto custom-scrollbar p-4 sm:p-6 space-y-5">
            {isLoadingSummary ? (
              <div className="py-10 flex flex-col items-center justify-center gap-3 text-on-surface-variant">
                <Loader2 className="w-6 h-6 animate-spin text-primary" />
                <p className="font-sans text-xs">Levantando seus registros para exclusão...</p>
              </div>
            ) : isSummaryError || !summary ? (
              <div className="bg-error/10 border border-error/40 p-4 space-y-3 text-center">
                <p className="font-sans text-xs text-on-surface">
                  Não foi possível carregar o resumo de dados da sua conta.
                </p>
                <button
                  type="button"
                  onClick={() => refetchSummary()}
                  className="inline-flex items-center gap-2 bg-surface-container border border-outline-variant hover:border-primary px-3 py-1.5 font-sans text-xs font-bold uppercase tracking-wider text-on-surface cursor-pointer"
                >
                  <RefreshCw className="w-3.5 h-3.5" />
                  Tentar novamente
                </button>
              </div>
            ) : (
              <>
                {/* Totais Gerais: Notas / NPCs / Bestas */}
                <section className="space-y-2">
                  <span className="font-sans text-micro font-bold uppercase tracking-widest text-outline block">
                    Resumo Geral
                  </span>
                  <div className="grid grid-cols-3 gap-2.5">
                    <div className="bg-surface-container-low border border-outline-variant/40 p-3 text-center">
                      <span className="block font-mono text-lg font-bold text-on-surface">
                        {summary.notesCount}
                      </span>
                      <span className="font-sans text-micro text-on-surface-variant uppercase tracking-wider">
                        Notas
                      </span>
                    </div>
                    <div className="bg-surface-container-low border border-outline-variant/40 p-3 text-center">
                      <span className="block font-mono text-lg font-bold text-on-surface">
                        {summary.totalNpcsCount}
                      </span>
                      <span className="font-sans text-micro text-on-surface-variant uppercase tracking-wider">
                        NPCs
                      </span>
                    </div>
                    <div className="bg-surface-container-low border border-outline-variant/40 p-3 text-center">
                      <span className="block font-mono text-lg font-bold text-on-surface">
                        {summary.totalCustomBeastsCount}
                      </span>
                      <span className="font-sans text-micro text-on-surface-variant uppercase tracking-wider">
                        Bestas
                      </span>
                    </div>
                  </div>
                </section>

                {/* Personagens */}
                <section className="space-y-2">
                  <div className="flex items-center justify-between">
                    <span className="font-sans text-micro font-bold uppercase tracking-widest text-outline">
                      Personagens ({summary.characters.length})
                    </span>
                  </div>
                  {summary.characters.length === 0 ? (
                    <p className="font-sans text-caption text-on-surface-variant italic">
                      Nenhum personagem cadastrado.
                    </p>
                  ) : (
                    <div className="bg-surface-container-low border border-outline-variant/40 divide-y divide-outline-variant/20 max-h-40 overflow-y-auto custom-scrollbar">
                      {summary.characters.map((ch) => (
                        <div
                          key={ch.id}
                          className="px-3 py-2 flex items-center justify-between gap-2 text-xs"
                        >
                          <span className="font-serif text-sm text-on-surface font-medium truncate">
                            {ch.name}
                          </span>
                          <span className="font-mono text-micro uppercase tracking-widest text-primary shrink-0">
                            Nível {ch.level}
                          </span>
                        </div>
                      ))}
                    </div>
                  )}
                </section>

                {/* Campanhas como Mestre */}
                <section className="space-y-2">
                  <span className="font-sans text-micro font-bold uppercase tracking-widest text-outline block">
                    Campanhas como Mestre ({summary.campaigns.length})
                  </span>
                  {summary.campaigns.length === 0 ? (
                    <p className="font-sans text-caption text-on-surface-variant italic">
                      Nenhuma campanha sob sua mestria.
                    </p>
                  ) : (
                    <div className="space-y-2.5">
                      {summary.campaigns.map((camp) => {
                        const isExpanded = !!expandedCampaigns[camp.id];
                        return (
                          <div
                            key={camp.id}
                            className="bg-surface-container-low border border-outline-variant/40 p-3"
                          >
                            <button
                              type="button"
                              onClick={() => toggleCampaign(camp.id)}
                              className="w-full flex items-center justify-between gap-2 text-left cursor-pointer"
                            >
                              <div className="min-w-0">
                                <span className="font-serif text-sm text-on-surface font-semibold block truncate">
                                  {camp.name}
                                </span>
                                <span className="font-sans text-caption text-on-surface-variant block">
                                  {formatExistenceDuration(camp.createdAt)} •{' '}
                                  <span className="font-mono">{camp.chroniclesCount}</span>{' '}
                                  {camp.chroniclesCount === 1 ? 'crônica' : 'crônicas'}
                                  {camp.linkedPlayersCount > 0 && (
                                    <>
                                      {' • '}
                                      <span className="font-mono">{camp.linkedPlayersCount}</span>{' '}
                                      {camp.linkedPlayersCount === 1 ? 'jogador' : 'jogadores'}
                                    </>
                                  )}
                                </span>
                              </div>
                              {isExpanded ? (
                                <ChevronUp className="w-4 h-4 text-on-surface-variant shrink-0" />
                              ) : (
                                <ChevronDown className="w-4 h-4 text-on-surface-variant shrink-0" />
                              )}
                            </button>

                            {isExpanded && renderCampaignDetails(camp)}
                          </div>
                        );
                      })}
                    </div>
                  )}
                </section>

                {/* Transparência sobre dados anônimos */}
                <p className="font-sans text-caption text-on-surface-variant/80 border-l-2 border-outline-variant pl-3">
                  Feedbacks enviados anteriormente à plataforma são mantidos apenas de forma anônima, sem vínculo com sua conta.
                </p>

                {/* Campos de Confirmação e Reautenticação */}
                <section className="space-y-4 pt-3 border-t border-outline-variant/30">
                  <div className="flex flex-col gap-1.5">
                    <label
                      htmlFor="delete-account-email"
                      className="font-sans text-micro font-bold uppercase tracking-widest text-outline"
                    >
                      Digite seu e-mail ({targetEmail}) para confirmar
                    </label>
                    <div className="relative border-b border-outline-variant focus-within:border-error transition-colors py-1.5 flex items-center gap-2">
                      <Mail className="w-4 h-4 text-outline shrink-0" />
                      <input
                        id="delete-account-email"
                        type="email"
                        autoCapitalize="none"
                        autoCorrect="off"
                        spellCheck={false}
                        autoComplete="email"
                        placeholder={targetEmail}
                        value={confirmationEmail}
                        onChange={(e) => {
                          setConfirmationEmail(e.target.value);
                          if (errorMessage) setErrorMessage(null);
                        }}
                        disabled={deleteMutation.isPending}
                        className="w-full bg-transparent text-sm text-on-surface outline-none placeholder:text-outline/50"
                      />
                    </div>
                  </div>

                  <div className="flex flex-col gap-1.5">
                    <label
                      htmlFor="delete-account-password"
                      className="font-sans text-micro font-bold uppercase tracking-widest text-outline"
                    >
                      Senha Atual
                    </label>
                    <div className="relative border-b border-outline-variant focus-within:border-error transition-colors py-1.5 flex items-center gap-2">
                      <Lock className="w-4 h-4 text-outline shrink-0" />
                      <input
                        id="delete-account-password"
                        type={showPassword ? 'text' : 'password'}
                        autoComplete="current-password"
                        placeholder="Informe sua senha atual"
                        value={password}
                        onChange={(e) => {
                          setPassword(e.target.value);
                          if (errorMessage) setErrorMessage(null);
                        }}
                        disabled={deleteMutation.isPending}
                        className="w-full bg-transparent text-sm text-on-surface outline-none placeholder:text-outline/50"
                      />
                      <button
                        type="button"
                        onClick={() => setShowPassword((prev) => !prev)}
                        className="text-on-surface-variant hover:text-on-surface p-1 cursor-pointer"
                        aria-label={showPassword ? 'Ocultar senha' : 'Mostrar senha'}
                      >
                        {showPassword ? <EyeOff className="w-4 h-4" /> : <Eye className="w-4 h-4" />}
                      </button>
                    </div>
                  </div>

                  {errorMessage && (
                    <div
                      role="alert"
                      className="bg-error/15 border border-error/50 px-3 py-2 font-sans text-xs text-error"
                    >
                      {errorMessage}
                    </div>
                  )}
                </section>
              </>
            )}
          </div>

          {/* Sticky Footer — Cancelar como padrão (foco inicial e destaque primário) */}
          <div className="p-4 sm:p-5 border-t border-outline-variant/30 bg-surface-container-low flex flex-col-reverse sm:flex-row items-stretch sm:items-center justify-end gap-3 shrink-0">
            <button
              ref={cancelButtonRef}
              type="button"
              onClick={onClose}
              disabled={deleteMutation.isPending}
              className="bg-primary text-on-primary hover:bg-primary/90 font-sans text-xs font-bold uppercase tracking-wider px-5 py-2.5 transition-colors cursor-pointer disabled:opacity-50"
            >
              Cancelar
            </button>

            <button
              type="submit"
              disabled={!canSubmit}
              className="inline-flex items-center justify-center gap-2 bg-error/15 hover:bg-error text-error hover:text-on-error border border-error/60 font-sans text-xs font-bold uppercase tracking-wider px-5 py-2.5 transition-colors cursor-pointer disabled:opacity-40 disabled:cursor-not-allowed disabled:hover:bg-error/15 disabled:hover:text-error"
            >
              {deleteMutation.isPending ? (
                <>
                  <Loader2 className="w-4 h-4 animate-spin" />
                  <span>Removendo...</span>
                </>
              ) : cooldown > 0 ? (
                <>
                  <Trash2 className="w-4 h-4" />
                  <span>Remover Conta ({cooldown}s)</span>
                </>
              ) : (
                <>
                  <Trash2 className="w-4 h-4" />
                  <span>Remover Conta</span>
                </>
              )}
            </button>
          </div>
        </form>
      </div>
    </ModalOverlay>
  );
}
