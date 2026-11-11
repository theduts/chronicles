import React, { useState, useRef, useEffect } from 'react';
import PageHeader from './common/PageHeader';
import { motion, AnimatePresence } from 'motion/react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { toast } from 'sonner';
import { api } from '../services/api';
import { deleteImage, isDefinitiveReject, keyFromUrl, releaseImage, releaseImageIfUnshared, uploadImage } from '../services/api/upload';
import { useLoreQuery } from '../hooks/useLoreMutations';
import { useChroniclesQuery } from '../hooks/useChroniclesMutations';
import { useCampaignNpcs } from '../hooks/useNpcMutations';
import { getRetryAfterSeconds, showApiErrorToast, showRateLimitToast } from '../hooks/useApiErrorToast';
import { Map, Plus, Trash2, X, Link, Image as ImageIcon, Save, Sparkles, BookOpen, AlertTriangle, UserPlus, Copy, Check, Users, LogOut, RefreshCw, Mail, UserMinus, Loader2 } from 'lucide-react';
import { Campaign } from '../types';
import { useAppStore } from '../store/useAppStore';
import {
  useLeaveCampaign,
  useDetachPreview,
  usePendingInvites,
  useSendInvite,
  useRegenerateInviteCode,
  useCancelInvite,
  useRemovePlayer,
} from '../hooks/useCampaignManagement';
import { formatTicketDate } from './ReviewTicketDiff';
import { characterPhraseParts } from '../utils/characterPhrase';
import CustomSelect from './CustomSelect';
import Modal from './Modal';
import ConfirmDeleteModal from './ConfirmDeleteModal';
import Toggle from './Toggle';
import { ActionButton, SaveButton, AddButton, DeleteButton } from './ActionButtons';
import ImageWithFallback from './ImageWithFallback';

interface CampaignsViewProps {
  campaigns: Campaign[];
  setCampaigns: React.Dispatch<React.SetStateAction<Campaign[]>>;
  user: { name: string; email: string; role: 'player' | 'dm' };
  activeCampaignId: string;
  setActiveCampaignId: (id: string) => void;
}

const DEFAULT_IMAGE = "/images/history.webp";

/**
 * Toast de erro das ações da gestão da mesa. O interceptor já avisa em 403/404/5xx
 * (e trata 401/429): aqui só os demais status, para não duplicar o toast.
 */
function showManagementErrorToast(error: any): void {
  const status = error?.response?.status;
  if (status === 401 || status === 403 || status === 404 || status === 429 || status >= 500) return;
  showApiErrorToast(error);
}

/**
 * Frase "Aldric e Mira ficarão sem campanha {suffix}" com os nomes em destaque (D-12, D-13).
 * Retorna null quando não há personagens afetados: a frase inteira é omitida.
 */
export function renderCharacterPhrase(names: string[], suffix: string): React.ReactNode {
  const parts = characterPhraseParts(names);
  if (!parts) return null;
  return (
    <>
      {parts.map((part, index) =>
        part.kind === 'name' ? (
          <strong key={index} className="text-on-surface">{part.value}</strong>
        ) : (
          <React.Fragment key={index}>{part.value}</React.Fragment>
        ),
      )}{' '}
      {suffix}
    </>
  );
}

export default function CampaignsView({
  campaigns,
  setCampaigns,
  user,
  activeCampaignId,
  setActiveCampaignId
}: CampaignsViewProps) {
  const [showCreateModal, setShowCreateModal] = useState(false);
  const [selectedCampaign, setSelectedCampaign] = useState<Campaign | null>(null);
  const [campaignToDelete, setCampaignToDelete] = useState<Campaign | null>(null);
  const [campaignToLeave, setCampaignToLeave] = useState<Campaign | null>(null);
  const currentUserId = useAppStore((s) => s.user?.id);

  // DM Invite Modal states
  // Guardamos só o id: a modal lê a campanha da lista `campaigns`, nunca de uma cópia congelada.
  const [campaignForInviteId, setCampaignForInviteId] = useState<string | null>(null);
  const campaignForInvite = campaignForInviteId
    ? campaigns.find((c) => c.id === campaignForInviteId) ?? null
    : null;
  const [playerToRemove, setPlayerToRemove] = useState<{ userId: string; name: string } | null>(null);
  // A campanha pode sair da lista (excluída em outro lugar, acesso perdido) com a gestão aberta: sem limpar os ids,
  // a confirmação de remoção ficava aberta com o nome em branco e a busca de convites pendentes continuava rodando.
  useEffect(() => {
    if (campaignForInviteId && !campaignForInvite) {
      setCampaignForInviteId(null);
      setPlayerToRemove(null);
    }
  }, [campaignForInviteId, campaignForInvite]);
  const [playerEmailToInvite, setPlayerEmailToInvite] = useState('');
  const [inviteFeedback, setInviteFeedback] = useState<{ type: 'success' | 'error'; message: string } | null>(null);
  const [codeCopied, setCodeCopied] = useState(false);

  // Player Join Modal states
  const [showJoinModal, setShowJoinModal] = useState(false);
  const [joinCode, setJoinCode] = useState('');
  const [joinFeedback, setJoinFeedback] = useState<{ type: 'success' | 'error'; message: string } | null>(null);

  // Form states for creation
  const [newCampName, setNewCampName] = useState('');
  const [newCampSubtitle, setNewCampSubtitle] = useState('');
  const [newCampUniverse, setNewCampUniverse] = useState<'Medieval' | 'Cyberpunk' | 'Cthullu' | 'Outro'>('Medieval');
  const [newCampLore, setNewCampLore] = useState('');
  const [newCampIlustracaoType, setNewCampIlustracaoType] = useState<'link' | 'upload'>('link');
  const [newCampIlustracaoLink, setNewCampIlustracaoLink] = useState('');
  const [newCampIlustracaoFile, setNewCampIlustracaoFile] = useState<File | null>(null);
  const [newCampIlustracaoPreview, setNewCampIlustracaoPreview] = useState('');
  const [isUploadingIllustration, setIsUploadingIllustration] = useState(false);
  const fileInputRef = useRef<HTMLInputElement>(null);

  // Limpa o object URL do preview quando ele muda ou no desmonte
  useEffect(() => {
    return () => {
      if (newCampIlustracaoPreview) {
        URL.revokeObjectURL(newCampIlustracaoPreview);
      }
    };
  }, [newCampIlustracaoPreview]);

  // Form states for editing
  const [editCampName, setEditCampName] = useState('');
  const [editCampSubtitle, setEditCampSubtitle] = useState('');
  const [editCampUniverse, setEditCampUniverse] = useState<'Medieval' | 'Cyberpunk' | 'Cthullu' | 'Outro'>('Medieval');
  const [editCampLore, setEditCampLore] = useState('');
  const [editCampIlustracaoType, setEditCampIlustracaoType] = useState<'link' | 'upload'>('link');
  const [editCampIlustracaoLink, setEditCampIlustracaoLink] = useState('');
  const [editCampIlustracaoBase64, setEditCampIlustracaoBase64] = useState('');
  const [editCampIlustracaoFile, setEditCampIlustracaoFile] = useState<File | null>(null);
  const [uploadedIlustracaoUrl, setUploadedIlustracaoUrl] = useState<string | null>(null);
  const editFileInputRef = useRef<HTMLInputElement>(null);
  // Key do upload da edição ainda não persistido; é a que precisa ser devolvida se o usuário cancelar (WR-01).
  // Fica nula assim que o save dispara o PUT (que passa a ser o dono da key): daí em diante cancelar/fechar nunca a apaga.
  const pendingIlustracaoKeyRef = useRef<string | null>(null);
  // Upload cujo PUT falhou de forma ambígua (timeout/5xx/queda): pode estar vinculado à campanha ou não.
  // Cancelar/fechar nunca o libera; só um save confirmado (onSuccess) ou uma rejeição definitiva o resolve.
  const ambiguousIlustracaoRef = useRef<{ campaignId: string; url: string } | null>(null);
  const discardPendingIlustracao = () => {
    const key = pendingIlustracaoKeyRef.current;
    pendingIlustracaoKeyRef.current = null;
    releaseImage(key);
  };

  // Limpa o object URL da edição quando ele muda ou no desmonte (WR-02)
  useEffect(() => {
    return () => {
      if (editCampIlustracaoBase64 && editCampIlustracaoBase64.startsWith('blob:')) {
        URL.revokeObjectURL(editCampIlustracaoBase64);
      }
    };
  }, [editCampIlustracaoBase64]);

  const handleCloseEdit = () => {
    discardPendingIlustracao();
    if (editCampIlustracaoBase64 && editCampIlustracaoBase64.startsWith('blob:')) {
      URL.revokeObjectURL(editCampIlustracaoBase64);
    }
    setEditCampIlustracaoFile(null);
    setEditCampIlustracaoBase64('');
    setUploadedIlustracaoUrl(null);
    if (editFileInputRef.current) {
      editFileInputRef.current.value = '';
    }
    setSelectedCampaign(null);
  };

  const handleFileChange = (e: React.ChangeEvent<HTMLInputElement>, isEdit: boolean) => {
    const file = e.target.files?.[0];
    if (file) {
      if (isEdit) {
        if (editCampIlustracaoBase64 && editCampIlustracaoBase64.startsWith('blob:')) {
          URL.revokeObjectURL(editCampIlustracaoBase64);
        }
        discardPendingIlustracao();
        setEditCampIlustracaoFile(file);
        setUploadedIlustracaoUrl(null);
        setEditCampIlustracaoBase64(URL.createObjectURL(file));
      } else {
        if (newCampIlustracaoPreview) {
          URL.revokeObjectURL(newCampIlustracaoPreview);
        }
        setNewCampIlustracaoFile(file);
        setNewCampIlustracaoPreview(URL.createObjectURL(file));
      }
    }
  };

  const queryClient = useQueryClient();

  // Imagens dos outros itens da campanha em edição, para não liberar uma ilustração que outro item reutiliza (WR-04).
  const editingServerCampaignId = selectedCampaign && !selectedCampaign.id.startsWith('camp_') ? selectedCampaign.id : undefined;
  const { data: editingLore = [], isSuccess: isEditingLoreLoaded } = useLoreQuery(editingServerCampaignId);
  const { data: editingChronicles = [], isSuccess: isEditingChroniclesLoaded } = useChroniclesQuery(editingServerCampaignId);
  const { data: editingNpcs = [], isSuccess: isEditingNpcsLoaded } = useCampaignNpcs(editingServerCampaignId, { personaOnly: true });

  const createCampaignMutation = useMutation({
    mutationFn: async (payload: {
      name: string;
      subtitulo?: string;
      universo?: string;
      lore?: string;
      ilustracao?: string;
    }) => {
      const response = await api.post<Campaign>('/campaigns', payload);
      return response.data;
    },
    onSuccess: (data) => {
      queryClient.invalidateQueries({ queryKey: ['campaigns'] });
      if (data?.id) {
        setActiveCampaignId(data.id);
      }
    },
    onError: showApiErrorToast,
  });

  const updateCampaignMutation = useMutation({
    mutationFn: async ({ id, payload }: { id: string; payload: any }) => {
      const response = await api.put<Campaign>(`/campaigns/${id}`, payload);
      return response.data;
    },
    onSuccess: () => {
      queryClient.invalidateQueries({ queryKey: ['campaigns'] });
    },
  });

  const deleteCampaignMutation = useMutation({
    mutationFn: async (id: string) => {
      await api.delete(`/campaigns/${id}`);
    },
    onSuccess: () => {
      queryClient.invalidateQueries({ queryKey: ['campaigns'] });
      queryClient.invalidateQueries({ queryKey: ['characters'] });
      queryClient.invalidateQueries({ queryKey: ['campaign-characters'] });
      queryClient.invalidateQueries({ queryKey: ['campaigns-for-character'] });
    },
  });

  const leaveCampaignMutation = useLeaveCampaign();
  const leavePreview = useDetachPreview(campaignToLeave?.id ?? null, currentUserId, !!campaignToLeave);
  const deletePreview = useDetachPreview(campaignToDelete?.id ?? null, undefined, !!campaignToDelete);

  const handleLeaveCampaign = (camp: Campaign) => {
    leaveCampaignMutation.mutate(
      { campaignId: camp.id },
      {
        onSuccess: () => {
          toast.success('Você saiu de ' + camp.name);
          setCampaignToLeave(null);
          if (activeCampaignId === camp.id) {
            setActiveCampaignId('');
          }
        },
        // 403/404/5xx já têm toast no interceptor; os demais status ganham o toast aqui. O card permanece.
        onError: (error: any) => {
          showManagementErrorToast(error);
          setCampaignToLeave(null);
        },
      },
    );
  };

  const sendInviteMutation = useSendInvite();
  const regenerateCodeMutation = useRegenerateInviteCode();
  const pendingInvitesQuery = usePendingInvites(campaignForInviteId, !!campaignForInviteId);
  const cancelInviteMutation = useCancelInvite();
  const removePlayerMutation = useRemovePlayer();
  const removePreview = useDetachPreview(campaignForInviteId, playerToRemove?.userId, !!playerToRemove);

  // Espelha CampaignInviteService.MAX_PLAYERS_PER_CAMPAIGN e MAX_PENDING_INVITES_PER_CAMPAIGN (backend): ao mudar um, mude o outro.
  const MAX_PER_CAMPAIGN = 10;
  const playersCount = campaignForInvite?.players?.length ?? 0;
  const pendingCount = pendingInvitesQuery.data?.length ?? 0;
  const playersLimitReached = playersCount >= MAX_PER_CAMPAIGN;
  const pendingLimitReached = pendingCount >= MAX_PER_CAMPAIGN;
  const limitReached = playersLimitReached || pendingLimitReached;

  const joinCampaignMutation = useMutation({
    mutationFn: async (inviteCode: string) => {
      // O modal trata todos os erros do /join (toast do bloqueio e mensagens inline): sem toast global duplicado
      const response = await api.post<Campaign>('/campaigns/join', { inviteCode }, { skipGlobalErrorToast: true });
      return response.data;
    },
    onSuccess: (joinedCamp) => {
      queryClient.invalidateQueries({ queryKey: ['campaigns'] });
      if (joinedCamp?.id) {
        setCampaigns(prev => {
          const exists = prev.some(c => c.id === joinedCamp.id);
          return exists ? prev.map(c => c.id === joinedCamp.id ? joinedCamp : c) : [...prev, joinedCamp];
        });
        setActiveCampaignId(joinedCamp.id);
      }
      setShowJoinModal(false);
      setJoinCode('');
      setJoinFeedback(null);
    },
    onError: (err: any) => {
      const status = err.response?.status;
      const detail: unknown = err.response?.data?.detail;
      const code: unknown = err.response?.data?.code;
      let msg: string;
      if (status === 429) {
        showRateLimitToast(getRetryAfterSeconds(err), {
          id: 'join-rate-limit-toast',
          message: (countdown) => 'Muitas tentativas com código inválido. Tente novamente em ' + countdown,
        });
        msg = 'Muitas tentativas com código inválido. Aguarde para tentar de novo.';
      } else if (status === 409 && code === 'CAMPAIGN_FULL') {
        msg = 'Campanha cheia.';
      } else {
        msg = (typeof detail === 'string' && detail) || 'Código de convite inválido ou erro ao ingressar.';
      }
      setJoinFeedback({ type: 'error', message: msg });
    },
  });

  const handleCopyCode = async () => {
    if (!campaignForInvite?.inviteCode) return;
    try {
      await navigator.clipboard.writeText(campaignForInvite.inviteCode);
      setCodeCopied(true);
      setTimeout(() => setCodeCopied(false), 2000);
    } catch (err) {
      console.error('Failed to copy code: ', err);
    }
  };

  const handleRegenerateCode = () => {
    if (!campaignForInvite) return;
    regenerateCodeMutation.mutate(
      { campaignId: campaignForInvite.id },
      {
        onSuccess: () => {
          setCodeCopied(false);
          toast.success('Código regenerado. O código antigo não funciona mais');
        },
        onError: showManagementErrorToast,
      },
    );
  };

  const handleCancelInvite = (inviteId: string) => {
    if (!campaignForInvite) return;
    cancelInviteMutation.mutate(
      { campaignId: campaignForInvite.id, inviteId },
      {
        onSuccess: () => toast.success('Convite cancelado'),
        onError: showManagementErrorToast,
      },
    );
  };

  const handleConfirmRemovePlayer = () => {
    if (!campaignForInvite || !playerToRemove) return;
    const target = playerToRemove;
    removePlayerMutation.mutate(
      { campaignId: campaignForInvite.id, userId: target.userId },
      {
        onSuccess: () => {
          toast.success(target.name + ' foi removido da campanha');
          setPlayerToRemove(null);
        },
        // O jogador continua na lista; a confirmação fecha.
        onError: (error) => {
          showManagementErrorToast(error);
          setPlayerToRemove(null);
        },
      },
    );
  };

  const handleInvitePlayerSubmit = (e: React.FormEvent) => {
    e.preventDefault();
    if (!campaignForInvite || !playerEmailToInvite.trim() || limitReached) return;
    setInviteFeedback(null);
    sendInviteMutation.mutate(
      { campaignId: campaignForInvite.id, email: playerEmailToInvite.trim() },
      {
        onSuccess: () => {
          toast.success('Convite enviado! Se o usuário existir, ele será notificado');
          setPlayerEmailToInvite('');
          setInviteFeedback(null);
        },
        // Mantém o e-mail digitado; 409, 400 e o limite por hora trazem a mensagem no detail.
        onError: (err: any) => {
          const detail: unknown = err?.response?.data?.detail;
          const message =
            (typeof detail === 'string' && detail) || 'Não foi possível concluir a ação. Tente novamente.';
          setInviteFeedback({ type: 'error', message });
        },
      },
    );
  };

  const handleJoinCampaignSubmit = (e: React.FormEvent) => {
    e.preventDefault();
    if (!joinCode.trim()) return;
    setJoinFeedback(null);
    joinCampaignMutation.mutate(joinCode.trim().toUpperCase());
  };

  const handleCreateCampaign = (e: React.FormEvent) => {
    e.preventDefault();
    // Duplo clique ou Enter + clique: o modal fica aberto durante a requisição, então a segunda chamada é ignorada.
    if (createCampaignMutation.isPending || isUploadingIllustration || !newCampName.trim()) return;

    const ilustracao = newCampIlustracaoType === 'upload' 
      ? undefined 
      : (newCampIlustracaoLink.trim() || undefined);

    const payload = {
      name: newCampName.trim(),
      subtitulo: newCampSubtitle.trim(),
      universo: newCampUniverse,
      lore: newCampLore.trim(),
      ilustracao,
    };

    createCampaignMutation.mutate(payload, {
      onSuccess: async (createdCamp) => {
        if (createdCamp?.id) {
          setCampaigns(prev => [...prev, createdCamp]);
          setActiveCampaignId(createdCamp.id);
        }

        if (newCampIlustracaoType === 'upload' && newCampIlustracaoFile && createdCamp?.id) {
          setIsUploadingIllustration(true);
          let uploadSucceeded = false;
          let uploadedKey: string | undefined;
          try {
            const uploadRes = await uploadImage(newCampIlustracaoFile, createdCamp.id);
            if (uploadRes?.url) {
              uploadSucceeded = true;
              uploadedKey = uploadRes.key;
              const updatePayload = {
                name: createdCamp.name || newCampName.trim(),
                subtitulo: createdCamp.subtitulo || newCampSubtitle.trim(),
                universo: createdCamp.universo || newCampUniverse,
                lore: createdCamp.lore || newCampLore.trim(),
                ilustracao: uploadRes.url,
              };
              const updateResponse = await api.put<Campaign>(`/campaigns/${createdCamp.id}`, updatePayload);
              const updatedCamp = updateResponse.data;
              queryClient.invalidateQueries({ queryKey: ['campaigns'] });
              setCampaigns(prev => prev.map(c => c.id === updatedCamp.id ? updatedCamp : c));
            } else {
              if (uploadRes?.key) {
                deleteImage(uploadRes.key).catch(() => undefined);
              }
              toast.error('Campanha criada, mas o servidor não retornou a URL da ilustração.');
            }
          } catch (error: unknown) {
            const errObj = error as { response?: { data?: { detail?: unknown } }; message?: string } | undefined;
            const detail = errObj?.response?.data?.detail;
            const serverMsg = (typeof detail === 'string' && detail) || errObj?.message || 'Falha na operação';
            // Só apaga quando o servidor recusou de fato; em timeout/queda o PUT pode ter sido aplicado e a campanha já aponta para a imagem.
            const rejected = isDefinitiveReject(error);
            if (uploadedKey && rejected) {
              // A imagem ficou sem vínculo e ocuparia a cota para sempre; devolve o espaço.
              deleteImage(uploadedKey).catch(() => undefined);
            }
            if (uploadSucceeded && rejected) {
              toast.error(`Campanha criada, mas não foi possível vincular a ilustração: ${serverMsg}`);
            } else if (uploadSucceeded) {
              toast.error('Campanha criada, mas não foi possível confirmar o vínculo da ilustração. Verifique e tente novamente.');
            } else {
              toast.error(`Campanha criada, mas a ilustração não pôde ser enviada: ${serverMsg}`);
            }
          } finally {
            setIsUploadingIllustration(false);
          }
        }

        // Reset fields (só no sucesso, para não perder o que foi digitado se o servidor recusar)
        if (newCampIlustracaoPreview) {
          URL.revokeObjectURL(newCampIlustracaoPreview);
        }
        setNewCampName('');
        setNewCampSubtitle('');
        setNewCampUniverse('Medieval');
        setNewCampLore('');
        setNewCampIlustracaoLink('');
        setNewCampIlustracaoFile(null);
        setNewCampIlustracaoPreview('');
        if (fileInputRef.current) {
          fileInputRef.current.value = '';
        }
        setShowCreateModal(false);
      }
    });
  };

  const handleOpenEdit = (camp: Campaign) => {
    if (editCampIlustracaoBase64 && editCampIlustracaoBase64.startsWith('blob:')) {
      URL.revokeObjectURL(editCampIlustracaoBase64);
    }
    setSelectedCampaign(camp);
    setEditCampName(camp.name);
    setEditCampSubtitle(camp.subtitulo || '');
    setEditCampUniverse(camp.universo || 'Medieval');
    setEditCampLore(camp.lore || '');
    setEditCampIlustracaoFile(null);
    discardPendingIlustracao();
    setUploadedIlustracaoUrl(null);
    if (camp.ilustracao) {
      if (camp.ilustracao.startsWith('http') || camp.ilustracao.startsWith('/')) {
        setEditCampIlustracaoType('link');
        setEditCampIlustracaoLink(camp.ilustracao);
        setEditCampIlustracaoBase64('');
      } else {
        setEditCampIlustracaoType('upload');
        setEditCampIlustracaoLink('');
        setEditCampIlustracaoBase64(camp.ilustracao);
      }
    } else {
      setEditCampIlustracaoType('link');
      setEditCampIlustracaoLink('');
      setEditCampIlustracaoBase64('');
    }
  };

  const handleSaveCampaign = async (e: React.FormEvent) => {
    e.preventDefault();
    if (updateCampaignMutation.isPending || isUploadingIllustration || !selectedCampaign || !editCampName.trim()) return;

    let ilustracao = selectedCampaign.ilustracao;
    let uploadedUsedUrl: string | null = null;

    if (editCampIlustracaoType === 'link') {
      ilustracao = editCampIlustracaoLink.trim();
    } else if (uploadedIlustracaoUrl) {
      ilustracao = uploadedIlustracaoUrl;
      uploadedUsedUrl = uploadedIlustracaoUrl;
    } else if (editCampIlustracaoFile) {
      if (selectedCampaign.id.startsWith('camp_')) {
        toast.error('Campanhas locais ainda não sincronizadas não suportam upload de imagens para o servidor. Use um link público.');
        return;
      }
      try {
        setIsUploadingIllustration(true);
        const res = await uploadImage(editCampIlustracaoFile, selectedCampaign.id);
        ilustracao = res.url;
        uploadedUsedUrl = res.url;
        pendingIlustracaoKeyRef.current = res.key || keyFromUrl(res.url);
        setUploadedIlustracaoUrl(res.url);
      } catch (err) {
        showApiErrorToast(err);
        return;
      } finally {
        setIsUploadingIllustration(false);
      }
    } else if (editCampIlustracaoBase64 && !editCampIlustracaoBase64.startsWith('blob:')) {
      ilustracao = editCampIlustracaoBase64;
    }

    const payload = {
      name: editCampName.trim(),
      subtitulo: editCampSubtitle.trim(),
      universo: editCampUniverse,
      lore: editCampLore.trim(),
      ilustracao,
    };

    const campaignId = selectedCampaign.id;
    const previousKey = keyFromUrl(selectedCampaign.ilustracao);
    const previousUrl = selectedCampaign.ilustracao;
    // null = alguma fonte não carregou: a ilustração anterior não é liberada (prefere vazar cota a apagar imagem em uso).
    const otherUrls: (string | null | undefined)[] | null = editingServerCampaignId && isEditingLoreLoaded && isEditingChroniclesLoaded && isEditingNpcsLoaded
      ? [
          ...campaigns.filter((c) => c.id !== campaignId).map((c) => c.ilustracao),
          ...editingLore.map((l) => l.imageUrl),
          ...editingChronicles.map((c) => c.illustrationUrl),
          ...editingNpcs.flatMap((n) => [n.portraitUrl, n.image]),
        ]
      : null;
    // O save assume a posse da key: a partir daqui fechar/cancelar o modal não pode mais liberá-la (WR-01).
    const pendingKey = pendingIlustracaoKeyRef.current;
    pendingIlustracaoKeyRef.current = null;
    const ambiguous = ambiguousIlustracaoRef.current;
    const ambiguousUrl = ambiguous && ambiguous.campaignId === campaignId ? ambiguous.url : null;
    const applyLocalUpdate = () => {
      setCampaigns(prev => prev.map(c => {
        if (c.id === campaignId) {
          return {
            ...c,
            name: editCampName.trim(),
            subtitulo: editCampSubtitle.trim(),
            universo: editCampUniverse,
            lore: editCampLore.trim(),
            ilustracao
          };
        }
        return c;
      }));
      handleCloseEdit();
    };

    if (campaignId && !campaignId.startsWith('camp_')) {
      // A tela só muda depois que o servidor aceita; em falha o modal fica aberto com o que foi digitado (WR-09).
      updateCampaignMutation.mutate(
        { id: campaignId, payload },
        {
          onSuccess: () => {
            applyLocalUpdate();
            // Só agora o servidor confirmou o novo vínculo; a imagem antiga e um upload que não foi usado podem sair.
            const savedKey = keyFromUrl(ilustracao);
            if (previousKey && previousKey !== savedKey) releaseImageIfUnshared(previousUrl, otherUrls);
            if (pendingKey && pendingKey !== savedKey) releaseImage(pendingKey);
            // Um upload de tentativa ambígua anterior que não é o vínculo confirmado agora está órfão.
            if (ambiguousUrl && keyFromUrl(ambiguousUrl) !== savedKey) releaseImageIfUnshared(ambiguousUrl, otherUrls);
            ambiguousIlustracaoRef.current = null;
          },
          onError: (error) => {
            showManagementErrorToast(error);
            // Falha ambígua (timeout/5xx/queda): o PUT pode ter sido aplicado e a campanha já apontar para esta imagem.
            // Mantém o cache da URL para tentar de novo e registra a key como ambígua (cancelar não a libera);
            // ela é resolvida por um save confirmado ou por uma rejeição definitiva numa nova tentativa.
            if (uploadedUsedUrl) {
              if (isDefinitiveReject(error)) {
                setUploadedIlustracaoUrl(null);
                releaseImage(keyFromUrl(uploadedUsedUrl));
                if (ambiguousIlustracaoRef.current?.url === uploadedUsedUrl) ambiguousIlustracaoRef.current = null;
              } else {
                ambiguousIlustracaoRef.current = { campaignId, url: uploadedUsedUrl };
              }
            }
          },
        },
      );
    } else {
      applyLocalUpdate();
    }
  };

  const handleRemoveCampaign = (id: string) => {
    const applyLocalRemoval = () => {
      // O updater fica puro (o StrictMode o roda duas vezes); a troca da campanha ativa, que dispara um PATCH,
      // acontece fora dele (WR-09).
      const remaining = campaigns.filter(c => c.id !== id);
      setCampaigns(prev => prev.filter(c => c.id !== id));
      if (activeCampaignId === id) {
        setActiveCampaignId(remaining.length > 0 ? remaining[0].id : '');
      }
      setCampaignToDelete(null);
      if (selectedCampaign?.id === id) {
        handleCloseEdit();
      }
    };

    if (id && !id.startsWith('camp_')) {
      // Só remove da tela depois que o servidor confirma; em falha o diálogo continua aberto (WR-09).
      deleteCampaignMutation.mutate(id, { onSuccess: applyLocalRemoval, onError: showManagementErrorToast });
    } else {
      applyLocalRemoval();
    }
  };

  const enrichedCampaigns = campaigns.map(camp => {
    const universo = camp.universo || 'Medieval';
    return {
      ...camp,
      universo
    };
  });

  const activeCampaignObj = campaigns.find((c) => c.id === activeCampaignId);

  return (
    <div id="campaigns-container" className="space-y-8 pb-24 relative font-sans">
      <PageHeader
        title="Campanhas"
        subtitle={
          activeCampaignObj ? (
            <>Campanha ativa no momento: <strong className="text-primary">{activeCampaignObj.name}</strong></>
          ) : (
            'Crie e gerencie suas campanhas'
          )
        }
        actions={
          user.role === 'dm' ? (
            <div className="hidden md:block">
              <AddButton
                id="btn-new-campaign"
                onClick={() => setShowCreateModal(true)}
                label="Nova Campanha"
              />
            </div>
          ) : (
            <div className="hidden md:block">
              <AddButton
                id="btn-join-campaign"
                onClick={() => {
                  setJoinFeedback(null);
                  setJoinCode('');
                  setShowJoinModal(true);
                }}
                label="Entrar em Campanha"
                icon={UserPlus}
              />
            </div>
          )
        }
      />

      {/* Floating Add / Join Button for Mobile */}
      <button
        type="button"
        onClick={() => {
          if (user.role === 'dm') {
            setShowCreateModal(true);
          } else {
            setJoinFeedback(null);
            setJoinCode('');
            setShowJoinModal(true);
          }
        }}
        className="md:hidden fixed bottom-6 right-6 w-14 h-14 bg-primary text-on-primary rounded-full hover:bg-primary-container hover:text-on-primary-container transition-all flex items-center justify-center shadow-2xl border border-primary/50 z-40 cursor-pointer"
        title={user.role === 'dm' ? "Nova Campanha" : "Entrar em Campanha"}
        aria-label={user.role === 'dm' ? "Nova Campanha" : "Entrar em Campanha"}
      >
        <span className="material-symbols-outlined text-2xl">{user.role === 'dm' ? 'add' : 'group_add'}</span>
      </button>

      {/* Campaigns Grid */}
      <div id="campaigns-grid" className="grid grid-cols-1 md:grid-cols-2 lg:grid-cols-3 gap-6">
        {enrichedCampaigns.map((camp) => (
          <motion.div
            key={camp.id}
            onClick={() => handleOpenEdit(camp)}
            whileHover={{ y: -6, borderColor: 'var(--color-primary)' }}
            className={`group bg-surface-container-high border ${activeCampaignId === camp.id ? 'border-primary/80 shadow-[0_0_15px_rgba(255,107,107,0.15)]' : 'border-outline-variant/40'} p-5 flex flex-col justify-between cursor-pointer transition-all relative overflow-hidden`}
          >
            {/* Top Glowing Edge */}
            {activeCampaignId === camp.id && (
              <div className="absolute top-0 left-0 right-0 h-[2px] bg-primary animate-pulse" />
            )}

            {/* Background Cover Overlay */}
            <div className="relative h-44 mb-4 overflow-hidden bg-surface-container-lowest border border-outline-variant/20">
              <ImageWithFallback
                src={camp.ilustracao || DEFAULT_IMAGE}
                alt={camp.name}
                referrerPolicy="no-referrer"
                className="w-full h-full object-cover opacity-60 group-hover:opacity-85 group-hover:scale-105 transition-all duration-500"
                fallbackIcon={<Map className="w-12 h-12 stroke-[1.5]" />}
              />
              {/* Badge Universe */}
              <span className="absolute top-3 right-3 bg-black/80 border border-[#fbb1a9]/40 text-micro font-sans font-bold uppercase tracking-wider px-2 py-0.5 text-[#fbb1a9]">
                {camp.universo || 'Medieval'}
              </span>
              <div className="absolute bottom-3 left-3 flex items-center">
                <Toggle
                  checked={activeCampaignId === camp.id}
                  onChange={(checked) => {
                    if (checked) {
                      setActiveCampaignId(camp.id);
                    }
                  }}
                  title={activeCampaignId === camp.id ? "Campanha Ativa" : "Ativar Campanha"}
                  size="sm"
                  activeBgClass="bg-[#fbb1a9]"
                  activeCircleTextClass="text-[#fbb1a9]"
                />
              </div>
            </div>

            <div>
              <h3 className="font-serif text-lg text-on-surface font-bold group-hover:text-primary transition-colors leading-snug">
                {camp.name}
              </h3>
              {camp.subtitulo && (
                <p className="font-sans text-xs text-on-surface-variant font-medium mt-1 leading-relaxed line-clamp-1">
                  {camp.subtitulo}
                </p>
              )}
              <p className="font-sans text-xs text-on-surface-variant/70 mt-3 leading-relaxed line-clamp-3">
                {camp.lore || 'Nenhuma descrição detalhada da crônica foi registrada.'}
              </p>
            </div>

            <div className="border-t border-outline-variant/20 mt-5 pt-4 flex items-center justify-between">
              <span className="font-sans text-micro text-on-surface-variant/50 uppercase tracking-wider">
                Mestre:{' '}
                <strong
                  className="text-on-surface-variant inline-block max-w-[10rem] truncate align-bottom"
                  title={camp.isDm ? 'Você' : camp.dmName}
                >
                  {camp.isDm ? 'Você' : camp.dmName}
                </strong>
              </span>
              <div className="flex items-center gap-2">
                {camp.isDm && (
                  <button
                    type="button"
                    title="Vincular Jogadores à Campanha"
                    onClick={(e) => {
                      e.stopPropagation();
                      setInviteFeedback(null);
                      setPlayerEmailToInvite('');
                      setCodeCopied(false);
                      setCampaignForInviteId(camp.id);
                    }}
                    className="p-1.5 text-primary hover:text-on-primary hover:bg-primary/20 border border-primary/30 rounded-none transition-colors cursor-pointer flex items-center justify-center"
                  >
                    <UserPlus className="w-4 h-4" />
                  </button>
                )}
                {!camp.isDm && (
                  <button
                    type="button"
                    title="Sair da Campanha"
                    aria-label="Sair da Campanha"
                    onClick={(e) => {
                      e.stopPropagation();
                      setCampaignToLeave(camp);
                    }}
                    className="w-10 h-10 sm:w-8 sm:h-8 text-error border border-error/30 hover:bg-error-container/50 rounded-none transition-colors cursor-pointer flex items-center justify-center shrink-0"
                  >
                    <LogOut className="w-4 h-4" />
                  </button>
                )}
                <span className="font-sans text-micro text-primary group-hover:underline font-bold uppercase tracking-widest flex items-center gap-1">
                  {user.role === 'dm' ? 'Editar' : 'Ver Detalhes'} →
                </span>
              </div>
            </div>
          </motion.div>
        ))}

        {enrichedCampaigns.length === 0 && (
          <div className="col-span-full py-16 text-center border border-dashed border-outline-variant/40 bg-surface-container-lowest/20">
            <Map className="w-12 h-12 text-on-surface-variant/30 mx-auto mb-3 stroke-[1.2]" />
            <p className="font-serif text-base text-on-surface-variant font-medium">Nenhuma campanha registrada.</p>
          </div>
        )}
      </div>


      {/* MODAL: Nova Campanha */}
      <Modal
        isOpen={showCreateModal}
        onClose={() => setShowCreateModal(false)}
        title="Criar Nova Campanha"
        icon={<Map className="w-5 h-5 text-primary" />}
        maxWidth="max-w-lg"
        onSubmit={handleCreateCampaign}
        footer={
          <div className="flex justify-end w-full">
            <SaveButton
              type="submit"
              disabled={createCampaignMutation.isPending || isUploadingIllustration}
              label={isUploadingIllustration ? "Enviando Imagem..." : "Criar Campanha"}
              variant="primary-ghost"
            />
          </div>
        }
      >
        <div className="space-y-4 font-sans text-xs">
          <div>
            <label className="font-sans text-micro font-bold text-on-surface-variant uppercase tracking-widest mb-1.5 block">
              Nome da Campanha <span className="text-primary">*</span>
            </label>
            <div className="w-full">
              <input
                type="text"
                required
                maxLength={50}
                value={newCampName}
                onChange={(e) => setNewCampName(e.target.value)}
                placeholder="Ex: Tormenta de Cinzas"
                className={`w-full bg-surface-container border border-outline-variant text-sm px-3.5 py-2.5 focus:outline-none focus:border-primary placeholder-on-surface-variant/40 rounded-none ${newCampName.length >= 50 ? '!text-red-500 focus:!text-red-500 !font-bold' : 'text-on-surface'}`}
              />
              {newCampName.length >= 50 && (
                <div className="text-right mt-1 text-micro font-medium text-red-500/80">
                  Limite atingido (50)
                </div>
              )}
            </div>
          </div>

          <div>
            <label className="font-sans text-micro font-bold text-on-surface-variant uppercase tracking-widest mb-1.5 block">
              Subtítulo
            </label>
            <div className="w-full">
              <input
                type="text"
                maxLength={50}
                value={newCampSubtitle}
                onChange={(e) => setNewCampSubtitle(e.target.value)}
                placeholder="Ex: A Última Aliança Rúnica"
                className={`w-full bg-surface-container border border-outline-variant text-sm px-3.5 py-2.5 focus:outline-none focus:border-primary placeholder-on-surface-variant/40 rounded-none ${newCampSubtitle.length >= 50 ? '!text-red-500 focus:!text-red-500 !font-bold' : 'text-on-surface'}`}
              />
              {newCampSubtitle.length >= 50 && (
                <div className="text-right mt-1 text-micro font-medium text-red-500/80">
                  Limite atingido (50)
                </div>
              )}
            </div>
          </div>

          <div>
            <label className="font-sans text-micro font-bold text-on-surface-variant uppercase tracking-widest mb-1.5 block">
              Universo
            </label>
            <CustomSelect
              value={newCampUniverse}
              onChange={(e) => setNewCampUniverse(e.target.value as any)}
              variant="parchment"
              options={[
                { value: "Medieval", label: "Medieval" },
                { value: "Cyberpunk", label: "Cyberpunk" },
                { value: "Cthullu", label: "Cthullu" },
                { value: "Outro", label: "Outro" },
              ]}
            />
          </div>

          <div>
            <label className="font-sans text-micro font-bold text-on-surface-variant uppercase tracking-widest mb-1.5 block">
              Ilustração (Imagem de Capa)
            </label>
            <div className="flex gap-4 mb-3">
              <button
                type="button"
                onClick={() => setNewCampIlustracaoType('link')}
                className={`flex-1 py-2 border text-micro font-sans font-bold uppercase tracking-wider transition-all flex items-center justify-center gap-2 ${newCampIlustracaoType === 'link' ? 'bg-primary/10 border-primary text-primary' : 'border-outline-variant/40 text-on-surface-variant'}`}
              >
                <Link className="w-3 h-3" />
                Link da Imagem
              </button>
              <button
                type="button"
                onClick={() => setNewCampIlustracaoType('upload')}
                className={`flex-1 py-2 border text-micro font-sans font-bold uppercase tracking-wider transition-all flex items-center justify-center gap-2 ${newCampIlustracaoType === 'upload' ? 'bg-primary/10 border-primary text-primary' : 'border-outline-variant/40 text-on-surface-variant'}`}
              >
                <ImageIcon className="w-3 h-3" />
                Fazer Upload
              </button>
            </div>

            {newCampIlustracaoType === 'link' ? (
              <div className="w-full">
              <input
                  type="url"
                  maxLength={500}
                  value={newCampIlustracaoLink}
                  onChange={(e) => setNewCampIlustracaoLink(e.target.value)}
                  placeholder="Ex: https://imagens.com/minha-arte.jpg"
                  className={`w-full bg-surface-container border border-outline-variant text-sm px-3.5 py-2.5 focus:outline-none focus:border-primary placeholder-on-surface-variant/40 rounded-none ${newCampIlustracaoLink.length >= 500 ? '!text-red-500 focus:!text-red-500 !font-bold' : 'text-on-surface'}`}
                />
              {newCampIlustracaoLink.length >= 500 && (
                <div className="text-right mt-1 text-micro font-medium text-red-500/80">
                  Limite atingido (500)
                </div>
              )}
            </div>
            ) : (
              <div className="flex items-center gap-4">
                <button
                  type="button"
                  onClick={() => fileInputRef.current?.click()}
                  className="px-4 py-2 bg-surface-container-high border border-outline-variant/60 text-xs font-sans font-bold uppercase tracking-widest hover:bg-surface-container-high text-on-surface cursor-pointer"
                >
                  Selecionar Arquivo
                </button>
                <input
                  type="file"
                  ref={fileInputRef}
                  accept="image/*"
                  onChange={(e) => handleFileChange(e, false)}
                  className="hidden"
                />
                {newCampIlustracaoPreview ? (
                  <div className="flex items-center gap-2">
                    <ImageWithFallback
                      src={newCampIlustracaoPreview}
                      alt="Preview"
                      className="w-10 h-10 object-cover border border-outline-variant"
                    />
                    <span className="text-micro text-green-400 font-sans font-bold uppercase">Pronto!</span>
                  </div>
                ) : (
                  <span className="text-micro text-on-surface-variant uppercase font-bold tracking-wider">Nenhum arquivo selecionado</span>
                )}
              </div>
            )}
          </div>
        </div>
      </Modal>

      {/* MODAL: Visualizar / Editar Campanha */}
      <Modal
        isOpen={!!selectedCampaign}
        onClose={updateCampaignMutation.isPending ? () => undefined : handleCloseEdit}
        title={user.role === 'dm' ? 'Editar Campanha' : 'Detalhes da Campanha'}
        icon={<BookOpen className="w-5 h-5 text-primary" />}
        maxWidth="max-w-lg"
        onSubmit={user.role === 'dm' ? handleSaveCampaign : undefined}
        footer={
          user.role === 'dm' ? (
            <div className="flex items-center justify-between w-full">
              <DeleteButton
                type="button"
                onClick={() => setCampaignToDelete(selectedCampaign)}
                label="Remover"
                variant="danger-ghost"
              />
              <SaveButton
                type="submit"
                disabled={updateCampaignMutation.isPending || isUploadingIllustration}
                label="Salvar"
                variant="primary-ghost"
              />
            </div>
          ) : undefined
        }
      >
        <div className="space-y-4 font-sans text-xs">
          <div>
            <label className="font-sans text-micro font-bold text-on-surface-variant uppercase tracking-widest mb-1.5 block">
              Nome da Campanha <span className="text-primary">*</span>
            </label>
            <div className="w-full">
              <input
                type="text"
                required
                maxLength={50}
                disabled={user.role !== 'dm'}
                value={editCampName}
                onChange={(e) => setEditCampName(e.target.value)}
                className="w-full bg-surface-container border border-outline-variant text-on-surface text-sm px-3.5 py-2.5 focus:outline-none focus:border-primary disabled:opacity-50 rounded-none"
              />
              {editCampName.length >= 50 && (
                <div className="text-right mt-1 text-micro font-medium text-red-500/80">
                  Limite atingido (50)
                </div>
              )}
            </div>
          </div>

          <div>
            <label className="font-sans text-micro font-bold text-on-surface-variant uppercase tracking-widest mb-1.5 block">
              Subtítulo
            </label>
            <div className="w-full">
              <input
                type="text"
                maxLength={50}
                disabled={user.role !== 'dm'}
                value={editCampSubtitle}
                onChange={(e) => setEditCampSubtitle(e.target.value)}
                className={`w-full bg-surface-container border border-outline-variant text-sm px-3.5 py-2.5 focus:outline-none focus:border-primary disabled:opacity-50 rounded-none ${editCampSubtitle.length >= 50 ? '!text-red-500 focus:!text-red-500 !font-bold' : 'text-on-surface'}`}
              />
              {editCampSubtitle.length >= 50 && (
                <div className="text-right mt-1 text-micro font-medium text-red-500/80">
                  Limite atingido (50)
                </div>
              )}
            </div>
          </div>

          <div>
            <label className="font-sans text-micro font-bold text-on-surface-variant uppercase tracking-widest mb-1.5 block">
              Universo
            </label>
            <CustomSelect
              disabled={user.role !== 'dm'}
              value={editCampUniverse}
              onChange={(e) => setEditCampUniverse(e.target.value as any)}
              variant="parchment"
              options={[
                { value: "Medieval", label: "Medieval" },
                { value: "Cyberpunk", label: "Cyberpunk" },
                { value: "Cthullu", label: "Cthullu" },
                { value: "Outro", label: "Outro" },
              ]}
            />
          </div>

          {user.role === 'dm' && (
            <div>
              <label className="font-sans text-micro font-bold text-on-surface-variant uppercase tracking-widest mb-1.5 block">
                Ilustração (Imagem de Capa)
              </label>
              <div className="flex gap-4 mb-3">
                <button
                  type="button"
                  onClick={() => setEditCampIlustracaoType('link')}
                  className={`flex-1 py-2 border text-micro font-sans font-bold uppercase tracking-wider transition-all flex items-center justify-center gap-2 ${editCampIlustracaoType === 'link' ? 'bg-primary/10 border-primary text-primary' : 'border-outline-variant/40 text-on-surface-variant'}`}
                >
                  <Link className="w-3 h-3" />
                  Link da Imagem
                </button>
                <button
                  type="button"
                  onClick={() => setEditCampIlustracaoType('upload')}
                  className={`flex-1 py-2 border text-micro font-sans font-bold uppercase tracking-wider transition-all flex items-center justify-center gap-2 ${editCampIlustracaoType === 'upload' ? 'bg-primary/10 border-primary text-primary' : 'border-outline-variant/40 text-on-surface-variant'}`}
                >
                  <ImageIcon className="w-3 h-3" />
                  Fazer Upload
                </button>
              </div>

              {editCampIlustracaoType === 'link' ? (
                <div className="w-full">
              <input
                    type="url"
                    maxLength={500}
                    value={editCampIlustracaoLink}
                    onChange={(e) => setEditCampIlustracaoLink(e.target.value)}
                    placeholder="Ex: https://imagens.com/minha-arte.jpg"
                    className={`w-full bg-surface-container border border-outline-variant text-sm px-3.5 py-2.5 focus:outline-none focus:border-primary placeholder-on-surface-variant/40 rounded-none ${editCampIlustracaoLink.length >= 500 ? '!text-red-500 focus:!text-red-500 !font-bold' : 'text-on-surface'}`}
                  />
              {editCampIlustracaoLink.length >= 500 && (
                <div className="text-right mt-1 text-micro font-medium text-red-500/80">
                  Limite atingido (500)
                </div>
              )}
            </div>
              ) : (
                <div className="flex items-center gap-4">
                  <button
                    type="button"
                    onClick={() => editFileInputRef.current?.click()}
                    className="px-4 py-2 bg-surface-container-high border border-outline-variant/60 text-xs font-sans font-bold uppercase tracking-widest hover:bg-surface-container-high text-on-surface cursor-pointer"
                  >
                    Selecionar Arquivo
                  </button>
                  <input
                    type="file"
                    ref={editFileInputRef}
                    accept="image/*"
                    onChange={(e) => handleFileChange(e, true)}
                    className="hidden"
                  />
                  {editCampIlustracaoBase64 ? (
                    <div className="flex items-center gap-2">
                      <ImageWithFallback
                        src={editCampIlustracaoBase64}
                        alt="Preview"
                        className="w-10 h-10 object-cover border border-outline-variant"
                      />
                      <span className="text-micro text-green-400 font-sans font-bold uppercase">Pronto!</span>
                    </div>
                  ) : (
                    <span className="text-micro text-on-surface-variant uppercase font-bold tracking-wider">Nenhum arquivo selecionado</span>
                  )}
                </div>
              )}
            </div>
          )}

          {/* Cover Preview during editing */}
          {(editCampIlustracaoType === 'link' ? editCampIlustracaoLink : editCampIlustracaoBase64) && (
            <div className="mt-2 border border-outline-variant/30 h-28 overflow-hidden bg-black/40">
              <ImageWithFallback
                src={editCampIlustracaoType === 'link' ? editCampIlustracaoLink : editCampIlustracaoBase64}
                alt="Preview"
                referrerPolicy="no-referrer"
                className="w-full h-full object-cover opacity-75"
              />
            </div>
          )}
        </div>
      </Modal>

      {/* SUBMODAL: Confirmar Remoção de Campanha */}
      <ConfirmDeleteModal
        isOpen={!!campaignToDelete}
        onClose={() => setCampaignToDelete(null)}
        onConfirm={() => campaignToDelete && handleRemoveCampaign(campaignToDelete.id)}
        title="Remover Campanha"
        isLoading={deletePreview.isLoading || deleteCampaignMutation.isPending}
        description={
          <>
            Você tem certeza de que deseja remover permanentemente a campanha <strong className="text-on-surface">"{campaignToDelete?.name}"</strong>? Esta ação é irreversível e excluirá todos os dados associados a esta crônica.
            {deletePreview.isError ? (
              <> Os personagens desta campanha ficarão sem campanha (as fichas não são perdidas).</>
            ) : (
              deletePreview.data && (
                <>
                  {' '}
                  {renderCharacterPhrase(
                    deletePreview.data.map((item) => item.name),
                    '(as fichas não são perdidas). Alterações aguardando aprovação do Mestre serão descartadas.',
                  )}
                </>
              )
            )}
          </>
        }
      />

      {/* SUBMODAL: Confirmar Saída da Campanha */}
      <ConfirmDeleteModal
        isOpen={!!campaignToLeave}
        onClose={() => setCampaignToLeave(null)}
        onConfirm={() => campaignToLeave && handleLeaveCampaign(campaignToLeave)}
        title="Sair da Campanha"
        confirmText="Sair da campanha"
        isLoading={leaveCampaignMutation.isPending || leavePreview.isLoading}
        description={
          <p className="font-sans text-xs text-on-surface-variant leading-relaxed">
            Você deixará a campanha <strong className="text-on-surface">{campaignToLeave?.name}</strong>.{' '}
            {leavePreview.isError ? (
              <>Os seus personagens nesta campanha ficarão sem campanha (você não perde as fichas).{' '}</>
            ) : (
              leavePreview.data && (
                <>
                  {renderCharacterPhrase(
                    leavePreview.data.map((item) => item.name),
                    '(você não perde as fichas). Alterações que ainda aguardam aprovação do Mestre serão descartadas.',
                  )}{' '}
                </>
              )
            )}
            Para voltar, você precisa de um novo convite ou do código da campanha.
          </p>
        }
      />

      {/* MODAL: Vincular Jogadores à Campanha (Visão do Mestre) */}
      <Modal
        isOpen={!!campaignForInvite}
        onClose={() => {
          setCampaignForInviteId(null);
          setPlayerToRemove(null);
        }}
        title={`Vincular Jogador • ${campaignForInvite?.name || ''}`}
        icon={<UserPlus className="w-5 h-5 text-primary" />}
        maxWidth="max-w-lg"
      >
        <div className="space-y-6 font-sans text-xs">
          {/* 1. Código da Campanha */}
          <div className="bg-surface-container p-4 border border-outline-variant/50 space-y-2">
            <label className="font-sans text-micro font-bold text-on-surface-variant uppercase tracking-widest block">
              Código da Campanha
            </label>
            <p className="text-caption text-on-surface-variant/80 leading-relaxed">
              Compartilhe este código com os jogadores para que eles ingressem em <strong>+ Entrar em campanha</strong>. O código muda sozinho quando você remove um jogador.
            </p>
            <div className="flex items-center gap-2 mt-2">
              <div className="flex-1 min-w-0 bg-surface-container-highest px-3 py-2 border border-outline-variant font-mono text-sm tracking-widest font-bold text-primary select-all">
                {campaignForInvite?.inviteCode || 'NÃO GERADO'}
              </div>
              <button
                type="button"
                onClick={handleCopyCode}
                className="px-2.5 sm:px-3.5 py-2 border border-primary/50 bg-primary/10 hover:bg-primary hover:text-on-primary text-primary text-micro font-bold uppercase tracking-wider flex items-center gap-1.5 transition-all cursor-pointer shrink-0"
                title="Copiar Código"
              >
                {codeCopied ? (
                  <>
                    <Check className="w-3.5 h-3.5 text-green-400" />
                    <span>Copiado!</span>
                  </>
                ) : (
                  <>
                    <Copy className="w-3.5 h-3.5" />
                    <span>Copiar</span>
                  </>
                )}
              </button>
              <button
                type="button"
                onClick={handleRegenerateCode}
                disabled={regenerateCodeMutation.isPending}
                className="px-2.5 sm:px-3.5 py-2 border border-primary/50 bg-primary/10 hover:bg-primary hover:text-on-primary text-primary text-micro font-bold uppercase tracking-wider flex items-center gap-1.5 transition-all cursor-pointer shrink-0 disabled:opacity-50 disabled:cursor-not-allowed"
                title="Gerar um novo código"
              >
                <RefreshCw className={`w-3.5 h-3.5 ${regenerateCodeMutation.isPending ? 'animate-spin' : ''}`} />
                <span>Regenerar</span>
              </button>
            </div>
          </div>

          {/* 2. Email do Jogador */}
          <form onSubmit={handleInvitePlayerSubmit} className="space-y-3">
            <label className="font-sans text-micro font-bold text-on-surface-variant uppercase tracking-widest block">
              Convidar por e-mail
            </label>
            <p className="text-caption text-on-surface-variant/80 leading-relaxed">
              Só usuários já cadastrados podem ser convidados. O convidado precisa aceitar para entrar na campanha.
            </p>
            <div className="flex flex-col sm:flex-row gap-2">
              <input
                type="email"
                required
                value={playerEmailToInvite}
                onChange={(e) => setPlayerEmailToInvite(e.target.value)}
                disabled={sendInviteMutation.isPending || limitReached}
                placeholder="jogador@email.com"
                className="flex-1 min-w-0 bg-surface-container border border-outline-variant text-on-surface text-sm px-3.5 py-2.5 focus:outline-none focus:border-primary placeholder-on-surface-variant/40 rounded-none disabled:opacity-50"
              />
              <button
                type="submit"
                disabled={sendInviteMutation.isPending || limitReached}
                className="px-4 py-2.5 bg-primary text-on-primary hover:bg-primary-container hover:text-on-primary-container font-sans text-xs font-bold uppercase tracking-wider transition-all disabled:opacity-50 cursor-pointer flex items-center justify-center gap-1.5 shrink-0"
              >
                {sendInviteMutation.isPending ? 'Enviando...' : 'Enviar convite'}
              </button>
            </div>

            {/* Limite atingido (D-04): explicação logo abaixo do formulário desabilitado */}
            {limitReached && (
              <p className="text-caption text-on-surface-variant leading-relaxed">
                {playersLimitReached
                  ? 'Esta campanha já tem 10 jogadores. Remova um jogador para convidar mais.'
                  : 'Esta campanha já tem 10 convites pendentes. Cancele um convite ou aguarde a resposta.'}
              </p>
            )}

            {/* Erro do servidor (409, 400, limite por hora): mantém o e-mail digitado */}
            {inviteFeedback && (
              <div
                role="alert"
                className="p-2.5 text-xs border bg-red-950/40 border-red-500/50 text-red-300"
              >
                {inviteFeedback.message}
              </div>
            )}
          </form>

          {/* 3. Convites pendentes */}
          <div className="border-t border-outline-variant/30 pt-4">
            <div className="flex items-center justify-between gap-2 mb-2">
              <label className="font-sans text-micro font-bold text-on-surface-variant uppercase tracking-widest flex items-center gap-1.5">
                <Mail className="w-3.5 h-3.5" />
                Convites pendentes
              </label>
              <span
                className={`font-sans text-micro font-bold uppercase tracking-widest ${
                  pendingLimitReached ? 'text-primary' : 'text-on-surface-variant'
                }`}
              >
                Pendentes {pendingCount}/{MAX_PER_CAMPAIGN}
              </span>
            </div>
            {pendingInvitesQuery.isLoading ? (
              <p className="text-caption text-on-surface-variant/70 italic">Consultando os convites...</p>
            ) : pendingInvitesQuery.isError ? (
              <p className="text-caption text-on-surface-variant/70">
                Não foi possível carregar os convites. Tente novamente em instantes.
              </p>
            ) : pendingCount === 0 ? (
              <p className="text-caption text-on-surface-variant/70 italic">Nenhum convite pendente.</p>
            ) : (
              <div className="space-y-2 max-h-48 overflow-y-auto custom-scrollbar pr-1">
                {pendingInvitesQuery.data?.map((invite) => {
                  const isCancelling =
                    cancelInviteMutation.isPending && cancelInviteMutation.variables?.inviteId === invite.id;
                  return (
                    <div
                      key={invite.id}
                      className="bg-surface-container border border-outline-variant/30 p-4 flex items-center justify-between gap-2"
                    >
                      <div className="min-w-0 flex-1">
                        <span className="block text-sm font-bold text-on-surface truncate" title={invite.inviteeName}>
                          {invite.inviteeName}
                        </span>
                        <span className="block text-xs text-on-surface-variant truncate" title={invite.inviteeEmail}>
                          {invite.inviteeEmail}
                        </span>
                        <span className="block font-sans text-micro font-bold text-on-surface-variant/70 uppercase tracking-widest mt-1">
                          Enviado em {formatTicketDate(invite.createdAt)}
                        </span>
                      </div>
                      <button
                        type="button"
                        onClick={() => handleCancelInvite(invite.id)}
                        disabled={isCancelling}
                        title={`Cancelar convite para ${invite.inviteeName}`}
                        aria-label={`Cancelar convite para ${invite.inviteeName}`}
                        className="shrink-0 w-10 h-10 sm:w-8 sm:h-8 flex items-center justify-center text-error border border-error/30 hover:bg-error-container/50 transition-colors cursor-pointer disabled:opacity-50 disabled:cursor-not-allowed rounded-none"
                      >
                        {isCancelling ? <Loader2 className="w-4 h-4 animate-spin" /> : <X className="w-4 h-4" />}
                      </button>
                    </div>
                  );
                })}
              </div>
            )}
          </div>

          {/* 4. Jogadores */}
          <div className="border-t border-outline-variant/30 pt-4">
            <label
              className={`font-sans text-micro font-bold uppercase tracking-widest mb-2 flex items-center gap-1.5 ${
                playersLimitReached ? 'text-primary' : 'text-on-surface-variant'
              }`}
            >
              <Users className="w-3.5 h-3.5" />
              Jogadores {playersCount}/{MAX_PER_CAMPAIGN}
            </label>
            {campaignForInvite && campaignForInvite.players.length > 0 ? (
              <div className="space-y-2 max-h-48 overflow-y-auto custom-scrollbar pr-1">
                {campaignForInvite.players.map((player) => (
                  <div
                    key={player.userId}
                    className="bg-surface-container border border-outline-variant/30 p-4 flex items-center justify-between gap-2"
                  >
                    <div className="min-w-0 flex-1">
                      <span className="block text-sm font-bold text-on-surface truncate" title={player.name}>
                        {player.name}
                      </span>
                      {player.email && (
                        <span className="block text-xs text-on-surface-variant truncate" title={player.email}>
                          {player.email}
                        </span>
                      )}
                    </div>
                    <button
                      type="button"
                      onClick={() => setPlayerToRemove({ userId: player.userId, name: player.name })}
                      title={`Remover ${player.name} da campanha`}
                      aria-label={`Remover ${player.name} da campanha`}
                      className="shrink-0 w-10 h-10 sm:w-8 sm:h-8 flex items-center justify-center text-error border border-error/30 hover:bg-error-container/50 transition-colors cursor-pointer rounded-none"
                    >
                      <UserMinus className="w-4 h-4" />
                    </button>
                  </div>
                ))}
              </div>
            ) : (
              <p className="text-caption text-on-surface-variant/70 italic">
                Nenhum jogador na campanha ainda. Convide por e-mail ou compartilhe o código.
              </p>
            )}
          </div>
        </div>
      </Modal>

      {/* SUBMODAL: Confirmar Remoção de Jogador (empilha acima da modal de gestão) */}
      <ConfirmDeleteModal
        isOpen={!!playerToRemove}
        onClose={() => setPlayerToRemove(null)}
        onConfirm={handleConfirmRemovePlayer}
        title="Remover Jogador"
        confirmText="Remover jogador"
        isLoading={removePlayerMutation.isPending || removePreview.isLoading}
        description={
          <p className="font-sans text-xs text-on-surface-variant leading-relaxed">
            <strong className="text-on-surface">{playerToRemove?.name}</strong> será removido da campanha{' '}
            <strong className="text-on-surface">{campaignForInvite?.name}</strong>.{' '}
            {removePreview.isError ? (
              <>Os personagens desse jogador ficarão sem campanha (as fichas não são perdidas).{' '}</>
            ) : (
              removePreview.data && (
                <>
                  {renderCharacterPhrase(
                    removePreview.data.map((item) => item.name),
                    '(as fichas não são perdidas). Alterações aguardando aprovação do Mestre serão descartadas.',
                  )}{' '}
                </>
              )
            )}
            O código de convite da campanha será trocado.
          </p>
        }
      />

      {/* MODAL: Entrar em Campanha (Visão do Jogador) */}
      <Modal
        isOpen={showJoinModal}
        onClose={() => {
          setShowJoinModal(false);
          setJoinFeedback(null);
          setJoinCode('');
        }}
        title="Entrar em Campanha"
        icon={<UserPlus className="w-5 h-5 text-primary" />}
        maxWidth="max-w-md"
        onSubmit={handleJoinCampaignSubmit}
        footer={
          <div className="flex justify-end w-full">
            <SaveButton
              type="submit"
              disabled={joinCampaignMutation.isPending || !joinCode.trim()}
              label={joinCampaignMutation.isPending ? "Ingressando..." : "Ingressar na Mesa"}
              variant="primary-ghost"
            />
          </div>
        }
      >
        <div className="space-y-4 font-sans text-xs">
          <p className="text-xs text-on-surface-variant leading-relaxed">
            Digite o código de convite fornecido pelo Mestre da crônica para ingressar no grupo de aventureiros.
          </p>

          <div>
            <label className="font-sans text-micro font-bold text-on-surface-variant uppercase tracking-widest mb-1.5 block">
              Código da Campanha <span className="text-primary">*</span>
            </label>
            <input
              type="text"
              required
              maxLength={20}
              value={joinCode}
              onChange={(e) => {
                setJoinCode(e.target.value.toUpperCase());
                setJoinFeedback(null);
              }}
              placeholder="Ex: 8E54BC71A2F0"
              className="w-full bg-surface-container border border-outline-variant text-on-surface font-mono tracking-widest text-base px-3.5 py-2.5 focus:outline-none focus:border-primary placeholder-on-surface-variant/40 uppercase rounded-none"
            />
          </div>

          {joinFeedback && (
            <div
              className={`p-2.5 text-xs border ${
                joinFeedback.type === 'success'
                  ? 'bg-green-950/40 border-green-500/50 text-green-300'
                  : 'bg-red-950/40 border-red-500/50 text-red-300'
              }`}
            >
              {joinFeedback.message}
            </div>
          )}
        </div>
      </Modal>
    </div>
  );
}
