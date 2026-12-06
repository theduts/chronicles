import { create } from 'zustand';
import { persist, createJSONStorage } from 'zustand/middleware';
import { ActiveScreen, User } from '../types';

export interface LoginSession {
  username?: string | null;
  email?: string | null;
  role?: User['role'] | null;
  lastViewMode?: string | null;
  lastCampaignDmSession?: string | null;
  lastCampaignPlayerSession?: string | null;
}

interface AppState {
  token: string | null;
  user: User | null;
  activeScreen: ActiveScreen;
  viewRole: 'player' | 'dm';
  lastCampaignDm: string | null;
  lastCampaignPlayer: string | null;
  // Não persistido: indica que a sessão (modo/campanhas) foi confirmada com o servidor nesta carga
  sessionSynced: boolean;
  characterUnderEditId: string | null;
  // Não persistido: controle global da modal de Configurações (permite abrir sobre modais abertas)
  isSettingsOpen: boolean;
  settingsFocusSection: 'ai' | null;
  setToken: (token: string | null) => void;
  setUser: (user: User | null) => void;
  setActiveScreen: (screen: ActiveScreen) => void;
  setViewRole: (role: 'player' | 'dm') => void;
  setCharacterUnderEditId: (id: string | null) => void;
  openSettings: (focusSection?: 'ai') => void;
  closeSettings: () => void;
  toggleViewRole: () => void;
  setLastCampaign: (role: 'player' | 'dm', campaignId: string | null) => void;
  syncSession: (session: LoginSession | null) => void;
  login: (token: string, user: User, session?: LoginSession) => void;
  /**
   * Troca só token e usuário, sem mexer em tela, modo ou campanha. Usada quando o servidor devolve um token
   * novo para a mesma sessão (troca de e-mail/senha, sair de todos os dispositivos). Ao contrário de login(),
   * não volta para o dashboard nem zera a ficha em edição.
   */
  replaceSession: (token: string, user: User) => void;
  logout: () => void;
}

export const useAppStore = create<AppState>()(
  persist(
    (set) => ({
      token: null,
      user: null,
      activeScreen: 'login',
      viewRole: 'player',
      lastCampaignDm: null,
      lastCampaignPlayer: null,
      sessionSynced: false,
      characterUnderEditId: null,
      isSettingsOpen: false,
      settingsFocusSection: null,
      setToken: (token) => set({ token }),
      setUser: (user) => set({ user }),
      setActiveScreen: (activeScreen) => set({ activeScreen }),
      setViewRole: (viewRole) => set({ viewRole }),
      setCharacterUnderEditId: (characterUnderEditId) => set({ characterUnderEditId }),
      openSettings: (focusSection) =>
        set({ isSettingsOpen: true, settingsFocusSection: focusSection ?? null }),
      closeSettings: () =>
        set({ isSettingsOpen: false, settingsFocusSection: null }),
      setLastCampaign: (role, campaignId) =>
        set(role === 'dm' ? { lastCampaignDm: campaignId } : { lastCampaignPlayer: campaignId }),
      syncSession: (session) =>
        set((state) => {
          if (!session) {
            return { sessionSynced: true };
          }
          const updatedUser = state.user
            ? {
                ...state.user,
                ...(session.email ? { email: session.email } : {}),
                ...(session.username ? { username: session.username, name: session.username } : {}),
                ...(session.role ? { role: session.role } : {}),
              }
            : state.user;
          return {
            user: updatedUser,
            viewRole: session.lastViewMode?.toUpperCase() === 'DM' ? 'dm' : 'player',
            lastCampaignDm: session.lastCampaignDmSession ?? null,
            lastCampaignPlayer: session.lastCampaignPlayerSession ?? null,
            sessionSynced: true,
          };
        }),
      toggleViewRole: () => set((state) => ({ viewRole: state.viewRole === 'dm' ? 'player' : 'dm' })),
      login: (token, user, session) =>
        set({
          token,
          user,
          viewRole: session?.lastViewMode
            ? (session.lastViewMode.toUpperCase() === 'DM' ? 'dm' : 'player')
            : (user.role === 'ROLE_ADMIN' || user.role === 'dm') ? 'dm' : 'player',
          lastCampaignDm: session?.lastCampaignDmSession ?? null,
          lastCampaignPlayer: session?.lastCampaignPlayerSession ?? null,
          sessionSynced: true,
          activeScreen: 'dashboard',
          characterUnderEditId: null,
        }),
      replaceSession: (token, user) => set({ token, user }),
      logout: () =>
        set({
          token: null,
          user: null,
          viewRole: 'player',
          lastCampaignDm: null,
          lastCampaignPlayer: null,
          sessionSynced: false,
          activeScreen: 'login',
          characterUnderEditId: null,
          isSettingsOpen: false,
          settingsFocusSection: null,
        }),
    }),
    {
      name: 'chronicles-app-storage',
      storage: createJSONStorage(() => localStorage),
      partialize: (state) => ({
        token: state.token,
        user: state.user,
        activeScreen: state.token ? state.activeScreen : 'login',
        viewRole: state.viewRole,
        lastCampaignDm: state.lastCampaignDm,
        lastCampaignPlayer: state.lastCampaignPlayer,
        characterUnderEditId: state.token ? state.characterUnderEditId : null,
      }),
    }
  )
);

// Sincroniza troca de token e logout entre abas abertas (decisions/info_alteration.md §4.3)
if (typeof window !== 'undefined') {
  window.addEventListener('storage', (event) => {
    if (event.key !== 'chronicles-app-storage') {
      return;
    }
    const current = useAppStore.getState();
    if (!event.newValue) {
      if (current.token) {
        current.logout();
      }
      return;
    }
    try {
      const parsed = JSON.parse(event.newValue);
      const nextState = parsed?.state;
      const nextToken: string | null = nextState?.token ?? null;
      const nextUser: User | null = nextState?.user ?? null;

      if (!nextToken) {
        if (current.token) {
          current.logout();
        }
        return;
      }

      if (nextUser && (!current.token || !current.user || nextUser.id !== current.user.id)) {
        // Outra aba entrou (com outro usuário, ou enquanto esta estava deslogada): nada da sessão anterior
        // (tela, ficha em edição, modo, campanhas) pode continuar valendo. O cache do React Query é descartado
        // pela troca de token (queryClient.ts).
        useAppStore.setState({
          token: nextToken,
          user: nextUser,
          activeScreen: 'dashboard',
          characterUnderEditId: null,
          viewRole: nextState?.viewRole === 'dm' ? 'dm' : 'player',
          lastCampaignDm: nextState?.lastCampaignDm ?? null,
          lastCampaignPlayer: nextState?.lastCampaignPlayer ?? null,
          sessionSynced: false,
        });
        return;
      }

      if (nextToken !== current.token || JSON.stringify(nextUser) !== JSON.stringify(current.user)) {
        useAppStore.setState({
          token: nextToken,
          user: nextUser ?? current.user,
        });
      }
    } catch {
      // Ignora payload malformado no localStorage
    }
  });
}
