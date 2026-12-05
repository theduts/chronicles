import { isAdminUser } from './roles.ts';

export interface DirectEditCampaignRef {
  id: string;
  isDm?: boolean;
  dmId?: string;
}

export interface DirectEditUserRef {
  id?: string;
  role?: string;
}

/**
 * Decide se a ficha pode ser editada diretamente via PUT /characters/{id} sem abrir ticket
 * de revisão do Mestre: permitido quando não há campanha vinculada, quando o usuário é
 * ROLE_ADMIN ou quando é o Mestre daquela campanha específica (nunca baseado em userRole global).
 */
export function canEditCharacterDirectly(
  campaignId: string | null | undefined,
  user: DirectEditUserRef | null | undefined,
  campaigns: DirectEditCampaignRef[]
): boolean {
  if (!campaignId) return true;
  if (isAdminUser(user)) return true;
  const target = campaigns.find((c) => String(c.id) === String(campaignId));
  if (!target) return false;
  return target.isDm === true || (Boolean(user?.id) && target.dmId === user?.id);
}
