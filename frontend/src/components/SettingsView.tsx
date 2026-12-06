import React, { useEffect, useState } from 'react';
import { Character, Note } from '../types';
import { AnimatePresence } from 'motion/react';
import ModalOverlay from './common/ModalOverlay';
import { User, Mail, Lock, Sun, Moon, X, LogOut, Trash2 } from 'lucide-react';
import Toggle from './Toggle';
import { useMyReviewTickets } from '../hooks/useReviewTickets';
import { ReviewTicketStatusBadge, formatTicketDate } from './ReviewTicketDiff';
import ReviewTicketModal from './ReviewTicketModal';
import NotificationsBox from './NotificationsBox';
import DeleteAccountModal from './DeleteAccountModal';
import AccountSecurityModals, { AccountSecurityModalKind } from './AccountSecurityModals';
import AiSettingsSection from './ai/AiSettingsSection';

interface SettingsViewProps {
  isOpen: boolean;
  onClose: () => void;
  characters: Character[];
  notes: Note[];
  user: { name: string; email: string; role?: 'player' | 'dm' };
  isDarkMode: boolean;
  setIsDarkMode: (val: boolean) => void;
  onReviewRequest?: (campaignId: string) => void;
  reviewingCampaignId?: string | null;
  onAccountDeleted?: () => void;
  focusSection?: 'ai' | null;
}

export default function SettingsView({
  isOpen,
  onClose,
  characters,
  notes,
  user,
  isDarkMode,
  setIsDarkMode,
  onReviewRequest,
  reviewingCampaignId,
  onAccountDeleted,
  focusSection = null,
}: SettingsViewProps) {
  // Read theme and settings directly from localStorage or default

  const [activeSystem] = useState(() => {
    return localStorage.getItem('daemon_active_system') || 'Daemon RPG Standard';
  });

  const [activeSecurityModal, setActiveSecurityModal] = useState<AccountSecurityModalKind>(null);
  const [isDeleteAccountOpen, setIsDeleteAccountOpen] = useState(false);

  // Histórico real de pedidos de análise (tickets persistidos)
  const { data: reviewTickets = [], isLoading: isLoadingTickets } = useMyReviewTickets(isOpen);
  const [selectedTicketId, setSelectedTicketId] = useState<string | null>(null);
  const selectedTicket = reviewTickets.find((t) => t.id === selectedTicketId) ?? null;

  useEffect(() => {
    if (!isOpen || focusSection !== 'ai') return;
    const timer = window.setTimeout(() => {
      document.getElementById('settings-ai-section')?.scrollIntoView({
        behavior: 'smooth',
        block: 'center',
      });
    }, 80);
    return () => window.clearTimeout(timer);
  }, [isOpen, focusSection]);

  if (!isOpen) return null;

  // Handle toggling visual theme
  const handleToggleTheme = () => {
    setIsDarkMode(!isDarkMode);
  };

  return (
    <ModalOverlay className="fixed inset-0 bg-black/60 backdrop-blur-md z-[1200] flex items-center justify-center p-4 overflow-y-auto font-sans">
      


      {/* Main Settings Modal Box */}
      <div 
        id="settings-modal"
        className="bg-surface-container border border-outline-variant max-w-4xl w-full relative p-6 md:p-8 flex flex-col max-h-[90vh] shadow-2xl overflow-hidden parchment-texture"
      >
        {/* Modal Header (fixed) */}
        <div className="flex justify-between items-center border-b border-outline-variant pb-4 mb-6 shrink-0">
          <h2 className="font-serif text-2xl md:text-3xl text-on-surface font-medium min-w-0 pr-2 truncate">
            Configurações do Sistema
          </h2>
          <button
            type="button"
            onClick={onClose}
            className="shrink-0 text-on-surface-variant hover:text-on-surface transition-colors cursor-pointer p-1 -mr-1 rounded hover:bg-white/5"
            aria-label="Fechar"
            title="Fechar"
          >
            <X className="w-5 h-5" />
          </button>
        </div>

        {/* Modal Body Scroll Content */}
        <div className="space-y-8 flex-1 min-h-0 overflow-y-auto custom-scrollbar px-1 sm:px-2">

          {/* Grid Layout: Configs + Info */}
          <div className="grid grid-cols-1 lg:grid-cols-12 gap-8">
            
            {/* Left Column (8 cols): Interactive Controls */}
            <div className="lg:col-span-7 space-y-8">

              {/* Subsection: Notificações */}
              <NotificationsBox
                isOpen={isOpen}
                onReview={onReviewRequest}
                reviewingCampaignId={reviewingCampaignId}
              />

              {/* Subsection: Aparência Visual (Theme Toggle) */}
              <section className="space-y-4 bg-surface-container-low border border-outline-variant/40 p-5 rounded-none">
                <h4 className="font-serif text-base text-primary tracking-widest uppercase flex items-center gap-2">
                  {isDarkMode ? <Moon className="w-4.5 h-4.5 text-primary" /> : <Sun className="w-4.5 h-4.5 text-primary" />}
                  TEMA
                </h4>
                <p className="text-xs text-on-surface-variant leading-relaxed">
                  Escolha entre dia e noite
                </p>
                
                <div className="flex items-center gap-4 pt-1">
                  
                  {/* Custom Toggle Switch */}
                  <Toggle
                    checked={isDarkMode}
                    onChange={handleToggleTheme}
                    size="lg"
                    iconOn={<Moon className="w-3.5 h-3.5" />}
                    iconOff={<Sun className="w-3.5 h-3.5" />}
                    label={isDarkMode ? 'Noite' : 'Dia'}
                  />
                </div>
              </section>

              {/* Subsection: Dados Cadastrais / Alterar Dados */}
              <section className="space-y-4 bg-surface-container-low border border-outline-variant/40 p-5 rounded-none">
                <h4 className="font-serif text-base text-primary tracking-widest uppercase flex items-center gap-2">
                  <User className="w-4.5 h-4.5 text-primary" />
                  Dados de Identidade e Segurança
                </h4>
                <div className="space-y-2 text-xs">
                  <div className="flex items-center justify-between gap-2 py-1.5 border-b border-outline-variant/20">
                    <span className="text-outline shrink-0">Jogador:</span>
                    <span className="text-on-surface font-medium truncate">{user.name}</span>
                  </div>
                  <div className="flex items-center justify-between gap-2 py-1.5 border-b border-outline-variant/20">
                    <span className="text-outline shrink-0">Identidade (Email):</span>
                    <span className="text-on-surface font-medium truncate max-w-[180px] sm:max-w-xs">{user.email}</span>
                  </div>
                  <div className="flex items-center justify-between gap-2 py-1.5">
                    <span className="text-outline shrink-0">Chave de Entrada:</span>
                    <span className="text-on-surface font-mono">••••••••</span>
                  </div>
                </div>

                <div className="grid grid-cols-1 sm:grid-cols-3 gap-2 pt-2">
                  <button
                    type="button"
                    onClick={() => setActiveSecurityModal('username')}
                    className="inline-flex items-center justify-center gap-1.5 bg-surface-container hover:bg-primary-container border border-primary/40 hover:border-primary text-primary hover:text-on-surface font-sans text-micro font-bold py-2.5 px-3 tracking-wider uppercase transition-all duration-150 cursor-pointer"
                  >
                    <User className="w-3.5 h-3.5 shrink-0" />
                    <span>Nome</span>
                  </button>
                  <button
                    type="button"
                    onClick={() => setActiveSecurityModal('email')}
                    className="inline-flex items-center justify-center gap-1.5 bg-surface-container hover:bg-primary-container border border-primary/40 hover:border-primary text-primary hover:text-on-surface font-sans text-micro font-bold py-2.5 px-3 tracking-wider uppercase transition-all duration-150 cursor-pointer"
                  >
                    <Mail className="w-3.5 h-3.5 shrink-0" />
                    <span>E-mail</span>
                  </button>
                  <button
                    type="button"
                    onClick={() => setActiveSecurityModal('password')}
                    className="inline-flex items-center justify-center gap-1.5 bg-surface-container hover:bg-primary-container border border-primary/40 hover:border-primary text-primary hover:text-on-surface font-sans text-micro font-bold py-2.5 px-3 tracking-wider uppercase transition-all duration-150 cursor-pointer"
                  >
                    <Lock className="w-3.5 h-3.5 shrink-0" />
                    <span>Senha</span>
                  </button>
                </div>

                <div className="pt-2 border-t border-outline-variant/20">
                  <button
                    type="button"
                    onClick={() => setActiveSecurityModal('revoke')}
                    className="w-full inline-flex items-center justify-center gap-2 bg-surface-container hover:bg-surface-container-high border border-outline-variant text-on-surface font-sans text-xs font-bold py-2.5 tracking-wider uppercase transition-all duration-150 cursor-pointer"
                  >
                    <LogOut className="w-4 h-4" />
                    <span>Sair de todos os dispositivos</span>
                  </button>
                </div>
              </section>

              {/* Subsection: Configuração de Assistente AI (BYOK) */}
              <AiSettingsSection highlighted={focusSection === 'ai'} />

            </div>

            {/* Right Column (5 cols): Dynamic Statistics Resume */}
            <div className="lg:col-span-5 space-y-6">
              <div className="bg-surface-container-low border border-outline-variant/40 p-5 rounded-none space-y-5">
                <span className="font-sans text-micro text-primary tracking-widest font-bold uppercase block border-b border-outline-variant/30 pb-2">
                  Selo de Status e Atividade
                </span>

                {/* Big Stat Numbers */}
                <div className="grid grid-cols-2 gap-4">
                  <div className="bg-background border border-outline-variant/40 p-3 text-center">
                    <span className="block font-serif text-3xl text-on-surface font-bold">{characters.length}</span>
                    <span className="font-sans text-micro text-outline font-bold uppercase tracking-wider">Personagens</span>
                  </div>
                  <div className="bg-background border border-outline-variant/40 p-3 text-center">
                    <span className="block font-serif text-3xl text-on-surface font-bold">2</span>
                    <span className="font-sans text-micro text-outline font-bold uppercase tracking-wider">Campanhas Ativas</span>
                  </div>
                </div>

                {/* Auxiliary Stats */}
                <div className="space-y-2 text-xs">
                  <div className="flex justify-between py-1.5 border-b border-outline-variant/15">
                    <span className="text-on-surface-variant">Anotações Escritas:</span>
                    <span className="text-on-surface font-mono font-bold">{notes.length}</span>
                  </div>
                  <div className="flex justify-between py-1.5">
                    <span className="text-on-surface-variant">Sistema de Regras:</span>
                    <span className="text-primary font-bold font-sans text-micro tracking-wider uppercase truncate max-w-[140px]">{activeSystem}</span>
                  </div>
                </div>

                {/* History of Character Sheet Reviews */}
                <div className="space-y-3 pt-4 border-t border-outline-variant/30">
                  <span className="font-sans text-micro text-primary tracking-widest font-bold uppercase block mb-1">
                    Histórico de Pedidos de Análise
                  </span>

                  {isLoadingTickets ? (
                    <p className="text-caption text-on-surface-variant italic">Consultando os selos de análise...</p>
                  ) : reviewTickets.length === 0 ? (
                    <p className="text-caption text-on-surface-variant italic">Nenhum pedido de alteração enviado.</p>
                  ) : (
                    <div className="space-y-2.5 max-h-[320px] overflow-y-auto custom-scrollbar pr-1">
                      {reviewTickets.map((ticket) => (
                        <button
                          key={ticket.id}
                          type="button"
                          onClick={() => setSelectedTicketId(ticket.id)}
                          className="w-full bg-background/60 hover:bg-background border border-outline-variant/20 hover:border-primary/50 p-2 flex items-center justify-between gap-3 text-left transition-colors cursor-pointer"
                        >
                          <div className="min-w-0">
                            <span className="font-serif text-xs text-on-surface block font-semibold truncate">
                              #{ticket.ticketNumber} • {ticket.characterName}
                            </span>
                            <span className="font-sans text-micro text-on-surface-variant/70 block uppercase tracking-wider">
                              {formatTicketDate(ticket.createdAt)}
                            </span>
                          </div>
                          <div className="flex items-center shrink-0">
                            <ReviewTicketStatusBadge status={ticket.status} />
                          </div>
                        </button>
                      ))}
                    </div>
                  )}
                </div>

              </div>

              {/* Zona de Perigo: Remover Conta */}
              <section className="bg-surface-container-low border border-error/40 p-5 rounded-none space-y-3">
                <span className="font-sans text-micro text-error tracking-widest font-bold uppercase block border-b border-error/25 pb-2">
                  Zona de Perigo
                </span>
                <p className="font-sans text-caption text-on-surface-variant leading-relaxed">
                  A exclusão da conta é definitiva e remove permanentemente seus personagens, campanhas sob sua mestria e anotações.
                </p>
                <button
                  type="button"
                  onClick={() => setIsDeleteAccountOpen(true)}
                  className="w-full inline-flex items-center justify-center gap-2 bg-error/10 hover:bg-error border border-error/50 text-error hover:text-on-error font-sans text-xs font-bold py-2.5 tracking-wider uppercase transition-all duration-150 cursor-pointer"
                >
                  <Trash2 className="w-4 h-4" />
                  <span>Remover Conta</span>
                </button>
              </section>
            </div>

          </div>

        </div>

      </div>

      <AnimatePresence>
        {activeSecurityModal && (
          <AccountSecurityModals
            activeModal={activeSecurityModal}
            onClose={() => setActiveSecurityModal(null)}
            currentUsername={user.name}
            currentEmail={user.email}
          />
        )}
      </AnimatePresence>

      <ReviewTicketModal ticket={selectedTicket} onClose={() => setSelectedTicketId(null)} />

      <AnimatePresence>
        {isDeleteAccountOpen && (
          <DeleteAccountModal
            isOpen={isDeleteAccountOpen}
            onClose={() => setIsDeleteAccountOpen(false)}
            userEmail={user.email}
            onDeleted={() => {
              setIsDeleteAccountOpen(false);
              onAccountDeleted?.();
            }}
          />
        )}
      </AnimatePresence>

    </ModalOverlay>
  );
}
