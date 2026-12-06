import React, { useState, useEffect, useRef } from 'react';
import axios from 'axios';
import { QueryClientProvider, useQuery, useMutation, useQueryClient } from '@tanstack/react-query';
import { queryClient } from './queryClient';
import { api, setCampaignAccessLostHandler } from './services/api';
import { Character, Note, ActiveScreen, Campaign } from './types';
import { useAppStore } from './store/useAppStore';
import { useNavigationRouting } from './hooks/useNavigationRouting';
import { useCharacterMutations } from './hooks/useCharacterMutations';
import { useNoteMutations } from './hooks/useNoteMutations';
import Sidebar from './components/Sidebar';
import AuthView from './components/AuthView';
import ResetPasswordView from './components/ResetPasswordView';
import DashboardView from './components/DashboardView';
import CharactersListView from './components/CharactersListView';
import CharacterEditorView from './components/CharacterEditorView';
import NotesView from './components/NotesView';
import SettingsView from './components/SettingsView';
import ChroniclesView from './components/ChroniclesView';
import CampaignHistoryView from './components/CampaignHistoryView';
import NPCsView from './components/NPCsView';
import BestiaryView from './components/BestiaryView';
import CampaignsView from './components/CampaignsView';
import ViewRoleToggle from './components/ViewRoleToggle';
import ModalOverlay from './components/common/ModalOverlay';
import { AnimatePresence } from 'motion/react';
import ToastProvider from './components/ui/ToastProvider';
import { toast } from 'sonner';
import { showApiErrorToast } from './hooks/useApiErrorToast';
import { useUnreadNotificationCount, NOTIFICATIONS_KEY } from './hooks/useNotifications';
import { unreadBadgeLabel } from './utils/notifications';
import { usePendingReviewCount, pendingReviewBadgeLabel } from './hooks/useReviewTickets';
import { useViewModeMutation } from './hooks/useViewModeMutation';
import CountBadge from './components/common/CountBadge';
import { ACCOUNT_DELETION_LOCAL_STORAGE_KEYS } from './utils/accountDeletion';
import { clearUserAiConfig } from './utils/aiConfigStorage';

export async function fetchCampaignsForRole(
  role: 'player' | 'dm',
  options?: { skipGlobalErrorToast?: boolean }
): Promise<Campaign[]> {
  const response = await api.get<any[]>('/campaigns', {
    params: { role },
    skipGlobalErrorToast: options?.skipGlobalErrorToast,
  });
  return response.data.map((c) => ({
    id: String(c.id),
    name: c.name,
    dmName: c.dmName || '',
    players: Array.isArray(c.players) ? c.players : [],
    subtitulo: c.subtitulo,
    universo: c.universo,
    lore: c.lore,
    ilustracao: c.ilustracao || c.illustrationUrl,
    illustrationUrl: c.illustrationUrl || c.ilustracao,
    inviteCode: c.inviteCode,
    isDm: c.isDm,
  }));
}

// Verificações de acesso perdido em andamento por campanha: várias requisições falhando juntas
// consultam a lista uma única vez (D-15).
const accessLostChecks = new Map<string, Promise<boolean>>();

interface ErrorBoundaryProps {
  children: React.ReactNode;
}

interface ErrorBoundaryState {
  hasError: boolean;
  error: Error | null;
}

class ErrorBoundary extends React.Component<ErrorBoundaryProps, ErrorBoundaryState> {
  constructor(props: ErrorBoundaryProps) {
    super(props);
    this.state = { hasError: false, error: null };
  }

  static getDerivedStateFromError(error: Error): ErrorBoundaryState {
    return { hasError: true, error };
  }

  componentDidCatch(error: Error, errorInfo: React.ErrorInfo) {
    console.error("ErrorBoundary caught an error:", error, errorInfo);
  }

  render() {
    if (this.state.hasError) {
      return (
        <div className="flex flex-col items-center justify-center h-full p-8 text-center bg-background text-on-surface">
          <div className="p-6 bg-surface-container-high border border-red-500/30 rounded-lg max-w-lg shadow-xl">
            <h2 className="text-xl font-bold text-red-400 mb-2 font-serif">Ocorreu um erro ao renderizar este módulo</h2>
            <p className="text-xs text-on-surface-variant mb-4 font-mono">
              {this.state.error?.message || 'Erro inesperado'}
            </p>
            <button
              onClick={() => {
                this.setState({ hasError: false, error: null });
                window.location.reload();
              }}
              className="px-4 py-2 bg-primary text-on-primary text-xs font-bold uppercase tracking-wider rounded hover:bg-primary/90 transition-colors cursor-pointer"
            >
              Recarregar Módulo
            </button>
          </div>
        </div>
      );
    }
    return this.props.children;
  }
}

function MainApp() {
  const { user, token, logout, viewRole, toggleViewRole, lastCampaignDm, lastCampaignPlayer, setLastCampaign, sessionSynced, syncSession, characterUnderEditId, setCharacterUnderEditId } = useAppStore();
  const { activeScreen, setActiveScreen } = useNavigationRouting();
  const userRole: 'player' | 'dm' = viewRole;

  // Ao abrir/recarregar com token salvo, busca no servidor o modo e as últimas campanhas
  // (fonte de verdade), em vez de confiar no que ficou guardado no navegador.
  useEffect(() => {
    if (!token || sessionSynced) return;
    let cancelled = false;
    api.get('/users/me')
      .then((res) => { if (!cancelled) syncSession(res.data); })
      .catch(() => { if (!cancelled) syncSession(null); });
    return () => { cancelled = true; };
  }, [token, sessionSynced, syncSession]);

  const [isDarkMode, setIsDarkMode] = useState(() => {
    return localStorage.getItem('daemon_theme_toggle') !== 'light';
  });

  useEffect(() => {
    if (isDarkMode) {
      document.documentElement.classList.add('dark');
    } else {
      document.documentElement.classList.remove('dark');
    }
    localStorage.setItem('daemon_theme_toggle', isDarkMode ? 'dark' : 'light');
  }, [isDarkMode]);

  const isSettingsOpen = useAppStore((s) => s.isSettingsOpen);
  const settingsFocusSection = useAppStore((s) => s.settingsFocusSection);
  const openSettingsModal = useAppStore((s) => s.openSettings);
  const closeSettingsModal = useAppStore((s) => s.closeSettings);
  const setIsSettingsOpen = (open: boolean) => (open ? openSettingsModal() : closeSettingsModal());

  const [sidebarCollapsed, setSidebarCollapsed] = useState<boolean>(() => {
    try {
      const saved = localStorage.getItem('daemon_sidebar_collapsed');
      return saved === 'true';
    } catch (e) {
      return false;
    }
  });

  const queryClient = useQueryClient();

  const explicitSelectionClearRef = useRef(false);
  const activeCampaignIdRef = useRef('');
  const userRoleRef = useRef<'player' | 'dm'>(userRole);

  // Notificações não lidas: alimentam o badge do ícone do usuário (sem badge ao carregar ou em erro)
  const unreadCountQuery = useUnreadNotificationCount(!!token && !!user);
  const unreadNotificationCount = unreadCountQuery.isSuccess ? unreadCountQuery.data.unreadCount : 0;

  // Abrir Configurações atualiza as notificações (D-07)
  const openSettings = () => {
    setIsSettingsOpen(true);
    queryClient.invalidateQueries({ queryKey: NOTIFICATIONS_KEY });
  };

  const { setViewMode } = useViewModeMutation();
  const [charactersViewKey, setCharactersViewKey] = useState(0);
  const [pendingScrollToCentral, setPendingScrollToCentral] = useState(false);
  const reviewingCampaignRef = useRef(false);
  const [reviewingCampaignId, setReviewingCampaignId] = useState<string | null>(null);

  useEffect(() => {
    if (!pendingScrollToCentral || activeScreen !== 'characters') {
      return;
    }

    let attempts = 0;
    const interval = setInterval(() => {
      attempts++;
      const el = document.getElementById('central-de-solicitacoes');
      if (el) {
        clearInterval(interval);
        setPendingScrollToCentral(false);
        const prefersReducedMotion = window.matchMedia('(prefers-reduced-motion: reduce)').matches;
        el.scrollIntoView({ block: 'start', behavior: prefersReducedMotion ? 'auto' : 'smooth' });
        el.focus({ preventScroll: true });
      } else if (attempts >= 15) {
        clearInterval(interval);
        setPendingScrollToCentral(false);
      }
    }, 200);

    return () => clearInterval(interval);
  }, [pendingScrollToCentral, activeScreen]);

  const handleReviewFromNotification = async (campaignId: string) => {
    if (reviewingCampaignRef.current) return;
    reviewingCampaignRef.current = true;
    setReviewingCampaignId(campaignId);
    try {
      const dmCampaigns = await queryClient.fetchQuery({
        queryKey: ['campaigns', 'dm'],
        queryFn: () => fetchCampaignsForRole('dm', { skipGlobalErrorToast: true }),
        staleTime: 0,
      });

      const targetCampaign = dmCampaigns.find((c) => c.id === campaignId && c.isDm);
      if (!targetCampaign) {
        toast.error('Esta campanha não está mais disponível.');
        queryClient.invalidateQueries({ queryKey: NOTIFICATIONS_KEY });
        return;
      }

      setIsSettingsOpen(false);

      if (userRole !== 'dm') {
        setViewMode('dm');
      }

      if (lastCampaignDm !== campaignId) {
        setLastCampaign('dm', campaignId);
        api
          .patch('/users/me/last-campaign', { mode: 'DM', campaignId }, { skipGlobalErrorToast: true })
          .catch((err) => {
            console.error('Falha ao persistir última campanha:', err);
          });
      }

      setCharactersViewKey((prev) => prev + 1);
      setActiveScreen('characters');
      setPendingScrollToCentral(true);
    } catch (err) {
      if (!axios.isAxiosError(err) || err.response?.status !== 401) {
        toast.error('Não foi possível abrir a campanha. Tente novamente.');
      }
      queryClient.invalidateQueries({ queryKey: NOTIFICATIONS_KEY });
    } finally {
      reviewingCampaignRef.current = false;
      setReviewingCampaignId(null);
    }
  };

  // Campaign State fetched from backend REST API
  const { data: serverCampaigns } = useQuery<Campaign[]>({
    queryKey: ['campaigns', userRole],
    queryFn: () => fetchCampaignsForRole(userRole),
    enabled: !!token && !!user,
  });

  const [campaigns, setCampaigns] = useState<Campaign[]>([]);

  useEffect(() => {
    if (serverCampaigns !== undefined) {
      setCampaigns(serverCampaigns);
    }
  }, [serverCampaigns]);

  // Logout ou troca de usuário (inclusive vinda de outra aba): as campanhas do usuário anterior não podem
  // continuar na tela enquanto as novas carregam. Só reage a mudança real de id (não à montagem); as novas
  // chegam pelo efeito acima, já que a troca de token descarta o cache (queryClient.ts) e refaz a query.
  const previousUserIdRef = useRef(user?.id);
  useEffect(() => {
    if (previousUserIdRef.current !== user?.id) {
      previousUserIdRef.current = user?.id;
      setCampaigns([]);
    }
  }, [user?.id]);

  // Campanha ativa vem do banco (por modo) via store; trocar de modo troca de campanha.
  const activeCampaignId = (userRole === 'dm' ? lastCampaignDm : lastCampaignPlayer) ?? '';

  const pendingReviewQuery = usePendingReviewCount(activeCampaignId, !!token && !!user && userRole === 'dm');
  const pendingReviewCount = userRole === 'dm' && pendingReviewQuery.isSuccess ? pendingReviewQuery.data.count : 0;

  // Ajuste local (fallback): NUNCA grava no banco, para não sobrescrever a seleção salva
  // enquanto a lista de campanhas ainda carrega.
  const setActiveCampaignIdLocal = (id: string) => setLastCampaign(userRole, id || null);

  // Seleção explícita do usuário: atualiza o store e persiste no banco.
  const setActiveCampaignId = (id: string) => {
    // Limpar de propósito (sair da campanha, acesso perdido) não deve reescolher outra sozinho (D-14).
    explicitSelectionClearRef.current = !id;
    setLastCampaign(userRole, id || null);
    api.patch('/users/me/last-campaign', { mode: userRole.toUpperCase(), campaignId: id || null })
      .catch((error) => console.error('[LastCampaign] Falha ao salvar última campanha:', error));
  };

  // Valores atuais para o handler de acesso perdido, que é registrado uma única vez.
  activeCampaignIdRef.current = activeCampaignId;
  userRoleRef.current = userRole;
  const setActiveCampaignIdRef = useRef(setActiveCampaignId);
  setActiveCampaignIdRef.current = setActiveCampaignId;

  // Trocar de modo começa de novo: a limpeza explícita vale só para o modo em que aconteceu.
  useEffect(() => {
    explicitSelectionClearRef.current = false;
  }, [userRole]);

  // D-15: jogador removido com a campanha aberta. O próximo 403/404 de /campaigns/{id} da campanha
  // selecionada consulta a lista; se ela sumiu, limpa a seleção sem toast. Qualquer outro caso mostra o erro.
  useEffect(() => {
    setCampaignAccessLostHandler((campaignId, error) => {
      if (campaignId !== activeCampaignIdRef.current) {
        showApiErrorToast(error);
        return;
      }
      let check = accessLostChecks.get(campaignId);
      if (!check) {
        check = api
          .get<any[]>('/campaigns', {
            params: { role: userRoleRef.current },
            skipGlobalErrorToast: true,
          })
          .then((response) => response.data.some((c) => String(c.id) === campaignId))
          .finally(() => {
            accessLostChecks.delete(campaignId);
          });
        accessLostChecks.set(campaignId, check);
      }
      check
        .then((stillMember) => {
          if (stillMember) {
            showApiErrorToast(error);
            return;
          }
          if (activeCampaignIdRef.current === campaignId) {
            setActiveCampaignIdRef.current('');
          }
          queryClient.invalidateQueries({ queryKey: ['campaigns'] });
          queryClient.invalidateQueries({ queryKey: ['campaigns-for-character'] });
          queryClient.invalidateQueries({ queryKey: ['characters'] });
        })
        .catch(() => showApiErrorToast(error));
    });
    return () => setCampaignAccessLostHandler(null);
  }, [queryClient]);

  const {
    characters,
    isLoadingCharacters,
    fieldErrors,
    handleSaveCharacter: saveCharacterWithApi,
    handleSilentUpdateCharacter,
    handleDeleteCharacter,
    handleApproveCharacter,
    handleRejectCharacter,
    handleLevelUpCharacter,
    levelUpCharacterMutation,
    handleImportCharacters,
  } = useCharacterMutations(user, token, activeCampaignId, userRole, campaigns);

  const {
    notes,
    handleSaveNote,
    handleAddNote,
    handleDeleteNote,
    handleImportNotes,
  } = useNoteMutations(user, token);

  const [showCreateCampaignModal, setShowCreateCampaignModal] = useState(false);
  const [newCampaignName, setNewCampaignName] = useState('');
  const [selectedPlayers, setSelectedPlayers] = useState<string[]>([]);
  const [registeredPlayers, setRegisteredPlayers] = useState<string[]>([]);

  // Load available players from system accounts
  useEffect(() => {
    try {
      const logins = localStorage.getItem('daemon_mock_logins');
      if (logins) {
        const parsed = JSON.parse(logins);
        const emails: string[] = [];
        if (Array.isArray(parsed)) {
          parsed.forEach((p: any) => {
            if (p && p.email) emails.push(p.email);
          });
        } else if (typeof parsed === 'object') {
          Object.values(parsed).forEach((p: any) => {
            if (p && p.email) emails.push(p.email);
          });
        }
        setRegisteredPlayers(Array.from(new Set(emails.filter(e => !e.includes('teste_')))));
      } else {
        setRegisteredPlayers([]);
      }
    } catch (e) {
      setRegisteredPlayers([]);
    }
  }, [showCreateCampaignModal]);

  // Campaign dropdown visibility filter
  // O servidor já filtra por papel (role=dm|player); não há mais e-mails de outros usuários para comparar.
  const visibleCampaigns = !user
    ? []
    : userRole === 'dm'
      ? campaigns.filter(c => c.isDm === true)
      : campaigns;

  useEffect(() => {
    // Só corrige a seleção depois que a lista do servidor foi carregada e sincronizada.
    if (serverCampaigns === undefined || campaigns !== serverCampaigns) return;
    if (visibleCampaigns.length > 0) {
      const exists = visibleCampaigns.some(c => c.id === activeCampaignId);
      // Seleção esvaziada de propósito (saiu da campanha): não reescolher sozinho (D-14).
      if (!activeCampaignId && explicitSelectionClearRef.current) return;
      if (!exists) {
        // Lista já sincronizada: a campanha escolhida automaticamente também é salva no banco.
        setActiveCampaignId(visibleCampaigns[0].id);
      }
    } else if (activeCampaignId) {
      setActiveCampaignIdLocal('');
    }
  }, [campaigns, serverCampaigns, user, activeCampaignId, userRole]);

  useEffect(() => {
    if (activeScreen === 'campaign_history' && !activeCampaignId) {
      toast.error('Selecione ou crie uma campanha antes para acessar a História da Campanha!');
      setActiveScreen('campaigns');
    }
  }, [activeScreen, activeCampaignId]);

  const createCampaignModalMutation = useMutation({
    mutationFn: async (payload: { name: string; subtitulo?: string; universo?: string }) => {
      const response = await api.post<any>('/campaigns', payload);
      return response.data;
    },
    onSuccess: (data) => {
      queryClient.invalidateQueries({ queryKey: ['campaigns'] });
      if (data?.id) {
        const idStr = String(data.id);
        setActiveCampaignId(idStr);
      }
      setNewCampaignName('');
      setSelectedPlayers([]);
      setShowCreateCampaignModal(false);
    },
    onError: showApiErrorToast,
  });

  const handleCreateCampaign = (e: React.FormEvent) => {
    e.preventDefault();
    if (!newCampaignName.trim()) return;

    createCampaignModalMutation.mutate({
      name: newCampaignName.trim(),
      subtitulo: '',
      universo: 'Medieval',
    });
  };

  const [isMobileMenuOpen, setIsMobileMenuOpen] = useState(false);
  const [isMobileUserMenuOpen, setIsMobileUserMenuOpen] = useState(false);
  const [searchTerm, setSearchTerm] = useState('');

  useEffect(() => {
    localStorage.setItem('daemon_sidebar_collapsed', String(sidebarCollapsed));
  }, [sidebarCollapsed]);

  // Trocar Jogador/Mestre dentro do editor de personagem volta para a lista,
  // independente de qual controle disparou a troca.
  const prevViewRoleRef = useRef(viewRole);
  useEffect(() => {
    if (prevViewRoleRef.current !== viewRole) {
      prevViewRoleRef.current = viewRole;
      if (activeScreen === 'character_editor') {
        setActiveScreen('characters');
      }
    }
  }, [viewRole, activeScreen]);

  // NPCs e Bestiário são telas do Mestre: jogador (por URL ou ao alternar a visão) volta para a História.
  useEffect(() => {
    if (sessionSynced && viewRole !== 'dm' && (activeScreen === 'npcs' || activeScreen === 'bestiary')) {
      setActiveScreen('dashboard');
    }
  }, [sessionSynced, viewRole, activeScreen]);

  // Auth actions
  const handleLoginSuccess = (_name: string, _email: string, _role: 'player' | 'dm') => {
    setActiveScreen('dashboard');
  };

  const handleLogout = () => {
    setCampaigns([]);
    logout();
    setActiveScreen('login');
  };

  // Senha redefinida pelo link do e-mail: o servidor já encerrou todas as sessões da conta. Limpa também uma
  // sessão local antiga e troca a entrada do histórico (voltar não deve reabrir o link, que já foi usado).
  const handlePasswordResetDone = () => {
    setCampaigns([]);
    logout();
    setActiveScreen('login', false);
    window.history.replaceState({ screen: 'login' }, '', '/login');
    toast.success('Senha redefinida. Entre com a nova senha.');
  };

  const handleAccountDeleted = () => {
    const deletedUserId = user?.id ?? null;
    clearUserAiConfig(deletedUserId);
    ACCOUNT_DELETION_LOCAL_STORAGE_KEYS.forEach((key) => {
      try {
        localStorage.removeItem(key);
      } catch {
        // ignora erro de storage
      }
    });
    setCampaigns([]);
    queryClient.clear();
    setIsSettingsOpen(false);
    logout();
    setActiveScreen('login');
    toast.success('Sua conta foi removida permanentemente.');
  };

  const handleSaveCharacter = (updatedChar: Character) => {
    saveCharacterWithApi(updatedChar, () => {
      setActiveScreen('characters');
    });
  };

  // JSON settings restore/import
  const handleImportCampaignData = (data: { characters: Character[]; notes: Note[] }) => {
    if (data.characters) handleImportCharacters(data.characters);
    if (data.notes) handleImportNotes(data.notes);
  };

  // Filter components based on overall top-search and active view role
  const filteredCharacters = characters.filter((c) => {
    const matchesSearch =
      c.name.toLowerCase().includes(searchTerm.toLowerCase()) ||
      c.race.toLowerCase().includes(searchTerm.toLowerCase()) ||
      c.classKit.toLowerCase().includes(searchTerm.toLowerCase());
    if (!matchesSearch) return false;

    if (userRole === 'player') {
      // In player mode, only show characters owned by current user (or fallback to true if no userId assigned)
      return !c.userId || c.userId === user?.id;
    } else {
      // In DM mode, show campaign characters and NEVER DM's own characters
      return !c.userId || c.userId !== user?.id;
    }
  });

  const handleToggleRole = () => {
    toggleViewRole();
    if (activeScreen === 'character_editor') {
      setActiveScreen('characters');
    }
  };

  const filteredNotes = notes.filter((n) =>
    n.content.toLowerCase().includes(searchTerm.toLowerCase())
  );

  const currentUserSafe = user ? {
    id: user.id,
    name: user.name || user.username || 'Usuário',
    email: user.email || '',
    role: userRole,
  } : null;

  // O link de redefinição de senha abre com ou sem sessão (o e-mail pode ser aberto num navegador já logado)
  if (activeScreen === 'reset_password') {
    return (
      <ResetPasswordView
        onSuccess={handlePasswordResetDone}
        onRequestNewLink={() => {
          if (user) {
            handleLogout();
          }
          setActiveScreen('forgot_password');
        }}
        onBackToLogin={() => setActiveScreen(user ? 'dashboard' : 'login')}
      />
    );
  }

  // If unauthorized, showcase Login/Signup
  if (!user || !currentUserSafe) {
    return (
      <AuthView
        initialTab={activeScreen === 'signup' ? 'signup' : activeScreen === 'forgot_password' ? 'forgot' : 'login'}
        onNavigateTab={(tab) => setActiveScreen(tab === 'forgot' ? 'forgot_password' : tab)}
        onLoginSuccess={handleLoginSuccess}
      />
    );
  }

  // Aguarda a confirmação da sessão no servidor para não exibir a campanha/modo antigos
  if (!sessionSynced) {
    return (
      <div className="flex h-screen items-center justify-center bg-background text-on-surface-variant font-sans text-sm">
        Carregando...
      </div>
    );
  }

  return (
    <div className="flex h-screen overflow-hidden bg-background text-on-surface font-sans selection:bg-primary-container selection:text-on-primary-container relative">
      {/* Absolute Film Grain overlays */}
      <div className="noise-overlay"></div>

      {/* Shared Sidebar */}
      <Sidebar
        activeScreen={activeScreen}
        setActiveScreen={setActiveScreen}
        collapsed={sidebarCollapsed}
        setCollapsed={setSidebarCollapsed}
        onLogout={handleLogout}
        user={currentUserSafe}
        onOpenSettings={openSettings}
        onToggleRole={handleToggleRole}
        unreadNotifications={unreadNotificationCount}
        pendingReviews={pendingReviewCount}
      />

      {/* Main Column Wrapper */}
      <div className="flex flex-col flex-grow h-screen overflow-hidden relative">
        {/* TopNavBar - Hidden on PC & Tablet (md and up), visible on Mobile without title */}
        <header className="flex justify-between items-center px-6 h-16 w-full bg-background border-b border-outline-variant shrink-0 z-[100] md:hidden">
          {/* Mobile menu trigger toggle */}
          <button
            onClick={() => {
              setIsMobileMenuOpen(!isMobileMenuOpen);
              setIsMobileUserMenuOpen(false);
            }}
            className="text-primary flex items-center justify-center p-2 focus:outline-none cursor-pointer"
          >
            <span className="material-symbols-outlined text-2xl">
              {isMobileMenuOpen ? 'close' : 'menu'}
            </span>
          </button>

          {/* Mobile User Modal Trigger */}
          <button
            onClick={() => {
              setIsMobileUserMenuOpen(!isMobileUserMenuOpen);
              setIsMobileMenuOpen(false);
            }}
            className="text-primary flex items-center justify-center p-2 focus:outline-none cursor-pointer hover:text-on-surface transition-colors"
            title="Minha Conta"
          >
            <span className="relative inline-flex">
              <span className="material-symbols-outlined text-2xl">
                account_circle
              </span>
              <CountBadge count={unreadNotificationCount} srLabel={unreadBadgeLabel} />
            </span>
          </button>
        </header>

        {/* Mobile menu backdrop / click-outside handler */}
        {isMobileMenuOpen && (
          <div 
            className="fixed inset-0 top-16 bg-transparent z-[90] md:hidden"
            onClick={() => setIsMobileMenuOpen(false)}
          />
        )}

        {/* Global responsive mobile dropdown menu block */}
        <div
          className={`absolute top-16 left-0 right-0 bg-surface-container border-b border-outline-variant duration-300 md:hidden z-[100] flex flex-col shadow-2xl transition-all origin-top ease-[cubic-bezier(0.16,1,0.3,1)] overflow-hidden ${
            isMobileMenuOpen 
              ? 'opacity-100 scale-y-100 p-4 space-y-2 pointer-events-auto' 
              : 'opacity-0 scale-y-0 p-0 h-0 pointer-events-none border-b-0'
          }`}
        >
          <button
            onClick={() => {
              setActiveScreen('dashboard');
              setIsMobileMenuOpen(false);
            }}
            className={`w-full flex items-center gap-3 px-3 py-2 text-xs font-sans font-bold uppercase tracking-wider ${activeScreen === 'dashboard' ? 'text-primary' : 'text-on-surface-variant'}`}
          >
            <span className="material-symbols-outlined text-lg">history_edu</span>
            <span>História</span>
          </button>
          <button
            onClick={() => {
              setActiveScreen('chronicles');
              setIsMobileMenuOpen(false);
            }}
            className={`w-full flex items-center gap-3 px-3 py-2 text-xs font-sans font-bold uppercase tracking-wider ${activeScreen === 'chronicles' ? 'text-primary' : 'text-on-surface-variant'}`}
          >
            <span className="material-symbols-outlined text-lg">auto_stories</span>
            <span>Crônicas</span>
          </button>
          <button
            onClick={() => {
              setActiveScreen('campaigns');
              setIsMobileMenuOpen(false);
            }}
            className={`w-full flex items-center gap-3 px-3 py-2 text-xs font-sans font-bold uppercase tracking-wider ${activeScreen === 'campaigns' ? 'text-primary' : 'text-on-surface-variant'}`}
          >
            <span className="material-symbols-outlined text-lg">map</span>
            <span>Campanhas</span>
          </button>
          <button
            onClick={() => {
              setActiveScreen('characters');
              setIsMobileMenuOpen(false);
            }}
            className={`w-full flex items-center gap-3 px-3 py-2 text-xs font-sans font-bold uppercase tracking-wider ${activeScreen === 'characters' || activeScreen === 'character_editor' ? 'text-primary' : 'text-on-surface-variant'}`}
          >
            <span className="relative inline-flex shrink-0">
              <span className="material-symbols-outlined text-lg">groups</span>
              <CountBadge count={pendingReviewCount} srLabel={pendingReviewBadgeLabel} />
            </span>
            <span>{userRole === 'dm' ? 'Personagens' : 'Meus Personagens'}</span>
          </button>
          {userRole === 'dm' && (
            <>
              <button
                onClick={() => {
                  setActiveScreen('npcs');
                  setIsMobileMenuOpen(false);
                }}
                className={`w-full flex items-center gap-3 px-3 py-2 text-xs font-sans font-bold uppercase tracking-wider ${activeScreen === 'npcs' ? 'text-primary' : 'text-on-surface-variant'}`}
              >
                <span className="material-symbols-outlined text-lg">assignment_ind</span>
                <span>NPCs</span>
              </button>
              <button
                onClick={() => {
                  setActiveScreen('bestiary');
                  setIsMobileMenuOpen(false);
                }}
                className={`w-full flex items-center gap-3 px-3 py-2 text-xs font-sans font-bold uppercase tracking-wider ${activeScreen === 'bestiary' ? 'text-primary' : 'text-on-surface-variant'}`}
              >
                <span className="material-symbols-outlined text-lg">skull</span>
                <span>Bestiário</span>
              </button>
            </>
          )}
          <button
            onClick={() => {
              setActiveScreen('notes');
              setIsMobileMenuOpen(false);
            }}
            className={`w-full flex items-center gap-3 px-3 py-2 text-xs font-sans font-bold uppercase tracking-wider ${activeScreen === 'notes' ? 'text-primary' : 'text-on-surface-variant'}`}
          >
            <span className="material-symbols-outlined text-lg">description</span>
            <span>Anotações</span>
          </button>
        </div>

        {/* Mobile User Modal (Settings & Logout) */}
      <AnimatePresence>
        {isMobileUserMenuOpen && (
          <ModalOverlay className="fixed inset-0 bg-black/80 backdrop-blur-sm z-[200] flex items-center justify-center p-4 md:hidden">
            <div className="bg-surface-container border border-outline-variant w-full max-w-sm p-6 relative shadow-2xl">
              <button
                onClick={() => setIsMobileUserMenuOpen(false)}
                className="absolute top-4 right-4 text-on-surface-variant hover:text-on-surface cursor-pointer"
              >
                <span className="material-symbols-outlined text-xl">close</span>
              </button>
              
              <h3 className="font-serif text-lg text-primary font-bold uppercase tracking-wider mb-6 pb-4 border-b border-outline-variant/30">
                Minha Conta
              </h3>
              
              <div className="flex flex-col gap-3">
                <ViewRoleToggle />

                <button
                  onClick={() => {
                    openSettings();
                    setIsMobileUserMenuOpen(false);
                  }}
                  className="w-full flex items-center gap-3 bg-surface-container hover:bg-surface-container-high border border-outline-variant text-left text-xs font-bold font-sans uppercase tracking-wider text-on-surface hover:text-primary transition-colors cursor-pointer"
                >
                  <span className="material-symbols-outlined text-lg shrink-0 text-primary">settings</span>
                  <span>Configurações</span>
                </button>
                
                <button
                  onClick={() => {
                    handleLogout();
                    setIsMobileUserMenuOpen(false);
                  }}
                  className="w-full flex items-center gap-3 bg-surface-container hover:bg-surface-container-high border border-[#442222]/50 text-left text-xs font-bold font-sans uppercase tracking-wider text-red-400 hover:text-red-300 transition-colors cursor-pointer"
                >
                  <span className="material-symbols-outlined text-lg shrink-0 text-red-500">logout</span>
                  <span>Deslogar</span>
                </button>
              </div>
            </div>
          </ModalOverlay>
        )}
        </AnimatePresence>

        {/* Search status summary overlay if typing in main header */}
        {searchTerm && (
          <div className="bg-surface-container border-b border-outline-variant px-6 py-2.5 z-20 flex justify-between items-center text-xs text-on-surface-variant font-medium">
            <span>
              Mostrando resultados filtrando por <strong className="text-primary">"{searchTerm}"</strong>
            </span>
            <button
              onClick={() => setSearchTerm('')}
              className="font-sans text-micro text-primary tracking-widest uppercase font-bold hover:underline"
            >
              Ver todas as crônicas
            </button>
          </div>
        )}

        {/* Main Scrollable Area */}
        <main className={`flex-1 flex flex-col overflow-y-auto custom-scrollbar p-6 md:p-8 relative transition-colors duration-300 ${activeScreen === 'character_editor' ? 'character-editor-bg' : 'bg-background'}`}>
          {/* Main screens multiplexer */}
          <div key={activeScreen} className="max-w-7xl mx-auto w-full pb-12 animate-fadeIn">
            {activeScreen === 'dashboard' && (
              <DashboardView
                characters={characters}
                notes={notes}
                setActiveScreen={setActiveScreen}
                setCharacterUnderEditId={setCharacterUnderEditId}
                userRole={userRole}
                onApproveCharacter={handleApproveCharacter}
                activeCampaign={campaigns.find(c => c.id === activeCampaignId)}
                campaignId={activeCampaignId}
              />
            )}

            {activeScreen === 'characters' && (
              <CharactersListView
                key={charactersViewKey}
                characters={filteredCharacters}
                isLoading={isLoadingCharacters}
                setActiveScreen={setActiveScreen}
                setCharacterUnderEditId={setCharacterUnderEditId}
                onDeleteCharacter={handleDeleteCharacter}
                userRole={userRole}
                onApproveCharacter={handleApproveCharacter}
                onRejectCharacter={handleRejectCharacter}
                campaigns={visibleCampaigns}
                activeCampaignId={activeCampaignId}
              />
            )}

            {activeScreen === 'character_editor' && (
              <ErrorBoundary>
                <CharacterEditorView
                  characterId={characterUnderEditId}
                  characters={characters}
                  fieldErrors={fieldErrors}
                  onSave={handleSaveCharacter}
                  onSilentUpdate={handleSilentUpdateCharacter}
                  setActiveScreen={setActiveScreen}
                  onDelete={handleDeleteCharacter}
                  userRole={userRole}
                  onApprove={handleApproveCharacter}
                  onReject={handleRejectCharacter}
                  onLevelUp={handleLevelUpCharacter}
                  isLevelingUp={levelUpCharacterMutation.isPending}
                  campaigns={campaigns}
                />
              </ErrorBoundary>
            )}

            {activeScreen === 'notes' && (
              <NotesView
                notes={filteredNotes}
                onSaveNote={handleSaveNote}
                onAddNote={handleAddNote}
                onDeleteNote={handleDeleteNote}
              />
            )}

            {activeScreen === 'chronicles' && (
              <ChroniclesView
                userRole={userRole}
                campaignId={activeCampaignId}
                activeCampaign={campaigns.find(c => c.id === activeCampaignId)}
                onNavigateToHistory={() => setActiveScreen('campaign_history')}
                onNavigateToCampaigns={() => setActiveScreen('campaigns')}
              />
            )}

            {activeScreen === 'campaign_history' && (
              <CampaignHistoryView
                onBack={() => setActiveScreen('chronicles')}
                userRole={userRole}
                campaignId={activeCampaignId}
                activeCampaign={campaigns.find(c => c.id === activeCampaignId)}
                onNavigateToCampaigns={() => setActiveScreen('campaigns')}
              />
            )}

            {activeScreen === 'campaigns' && (
              <CampaignsView
                campaigns={visibleCampaigns}
                setCampaigns={setCampaigns}
                user={currentUserSafe}
                activeCampaignId={activeCampaignId}
                setActiveCampaignId={setActiveCampaignId}
              />
            )}

            {activeScreen === 'npcs' && (
              <NPCsView activeCampaignId={activeCampaignId} campaigns={visibleCampaigns} />
            )}

            {activeScreen === 'bestiary' && (
              <BestiaryView activeCampaignId={activeCampaignId} campaigns={visibleCampaigns} />
            )}

          </div>
          
          {/* Global Footer */}
          <footer className="mt-auto pt-8 pb-4 border-t border-outline-variant/30 flex flex-col md:flex-row justify-between items-center gap-4 opacity-50 px-0 sm:px-6 max-w-7xl mx-auto w-full">
            <p className="font-sans text-micro font-bold tracking-widest text-on-surface-variant uppercase text-center md:text-left leading-relaxed w-full">
              <span className="block sm:inline">© {new Date().getFullYear()} CHRONICLES</span>
              <span className="hidden sm:inline"> - </span>
              <span className="block sm:inline">TODOS DIREITOS RESERVADOS</span>
            </p>
          </footer>
        </main>
      </div>

      <AnimatePresence>
      {isSettingsOpen && (
        <SettingsView
          isOpen={isSettingsOpen}
          onClose={() => setIsSettingsOpen(false)}
          characters={characters}
          notes={notes}
          onReviewRequest={handleReviewFromNotification}
          reviewingCampaignId={reviewingCampaignId}
          user={{
            name: user?.name || user?.username || '',
            email: user?.email || '',
            role: (user?.role === 'dm' || user?.role === 'ROLE_ADMIN' ? 'dm' : 'player') as 'player' | 'dm',
          }}
          isDarkMode={isDarkMode}
          setIsDarkMode={setIsDarkMode}
          onAccountDeleted={handleAccountDeleted}
          focusSection={settingsFocusSection}
        />
      )}
      </AnimatePresence>

      {/* Beautifully Crafted Create Campaign Modal */}
    <AnimatePresence>
      {showCreateCampaignModal && (
        <ModalOverlay className="fixed inset-0 bg-black/80 backdrop-blur-sm z-[300] flex items-center justify-center p-4">
          <div className="bg-surface-container border border-outline-variant w-full max-w-md p-6 relative shadow-2xl">
            <button
              onClick={() => setShowCreateCampaignModal(false)}
              className="absolute top-4 right-4 text-on-surface-variant hover:text-on-surface cursor-pointer"
            >
              <span className="material-symbols-outlined text-xl">close</span>
            </button>

            <h3 className="font-serif text-xl text-primary font-bold uppercase tracking-wider mb-6">
              Criar Nova Campanha
            </h3>

            <form onSubmit={handleCreateCampaign} className="space-y-5">
              <div>
                <label className="block font-sans text-micro font-bold text-on-surface-variant uppercase tracking-widest mb-2">
                  Nome da Campanha
                </label>
                <input
                  type="text"
                  required
                  value={newCampaignName}
                  onChange={(e) => setNewCampaignName(e.target.value)}
                  placeholder="Ex: A Vingança de Trevas"
                  className="w-full bg-surface-container border border-outline-variant/60 text-on-surface font-sans text-xs px-4 py-3 focus:outline-none focus:border-primary placeholder-on-surface-variant/40"
                />
              </div>

              <div>
                <label className="block font-sans text-micro font-bold text-on-surface-variant uppercase tracking-widest mb-2">
                  Convidar Jogadores (E-mails)
                </label>
                <div className="bg-surface-container border border-outline-variant/60 max-h-40 overflow-y-auto p-3 space-y-2.5 custom-scrollbar">
                  {registeredPlayers.map((playerEmail) => {
                    const isSelected = selectedPlayers.includes(playerEmail);
                    return (
                      <label key={playerEmail} className="flex items-center gap-3 cursor-pointer group text-xs font-sans text-on-surface">
                        <input
                          type="checkbox"
                          checked={isSelected}
                          onChange={() => {
                            if (isSelected) {
                              setSelectedPlayers(prev => prev.filter(p => p !== playerEmail));
                            } else {
                              setSelectedPlayers(prev => [...prev, playerEmail]);
                            }
                          }}
                          className="accent-primary h-4 w-4 rounded-none cursor-pointer"
                        />
                        <span className="group-hover:text-primary transition-colors">
                          {playerEmail}
                        </span>
                      </label>
                    );
                  })}
                </div>
                <p className="font-sans text-micro text-on-surface-variant/60 mt-1.5 uppercase tracking-wider">
                  Jogadores selecionados serão capazes de ver esta campanha.
                </p>
              </div>

              <div className="flex gap-3 pt-4 border-t border-outline-variant/20">
                <button
                  type="button"
                  onClick={() => setShowCreateCampaignModal(false)}
                  className="flex-1 py-3 border border-outline-variant text-on-surface-variant hover:text-on-surface text-xs font-sans font-bold uppercase tracking-widest hover:border-white transition-all cursor-pointer text-center"
                >
                  Cancelar
                </button>
                <button
                  type="submit"
                  className="flex-1 py-3 bg-primary text-on-primary hover:bg-primary-container hover:text-on-primary-container text-xs font-sans font-bold uppercase tracking-widest transition-all cursor-pointer text-center"
                >
                  Criar
                </button>
              </div>
            </form>
          </div>
        </ModalOverlay>
      )}
      </AnimatePresence>
    </div>
  );
}

export default function App() {
  return (
    <QueryClientProvider client={queryClient}>
      <MainApp />
      <ToastProvider />
    </QueryClientProvider>
  );
}
