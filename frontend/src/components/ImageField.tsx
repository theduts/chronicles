import React, { useState, useEffect, useRef } from 'react';
import { Upload, Link as LinkIcon, Trash2, Pencil, Image as ImageIcon, User as UserIcon } from 'lucide-react';
import { toast } from 'sonner';
import ConfirmDeleteModal from './ConfirmDeleteModal';
import ImageWithFallback from './ImageWithFallback';
import { ActionButton } from './ActionButtons';
import { TEXT_LIMITS, limitReachedLabel } from '../constants/textLimits';
import { showApiErrorToast } from '../hooks/useApiErrorToast';
import {
  uploadKeyToDiscard,
  imageErrorMessage,
  removalConfirmCopy,
  removalToastMessage,
  type RemoveActor,
  type RemovalMode,
} from '../utils/imageField';
import {
  uploadImage,
  importImageFromUrl,
  deleteImage,
  isDefinitiveReject,
} from '../services/api/upload';

export type DeferredImageSelection = { kind: 'file'; file: File } | { kind: 'link'; url: string };

export interface ImageFieldProps {
  label: string;
  imageKey?: string | null;
  imageUrl?: string | null;
  originalKey?: string | null;
  campaignId?: string;
  variant: 'portrait' | 'banner';
  canRemove: boolean;
  removeActor: RemoveActor;
  removalMode?: RemovalMode;
  subjectName?: string;
  ownerName?: string;
  onChange: (key: string | null, url: string | null) => void | Promise<void>;
  onBusyChange?: (busy: boolean) => void;
  editable?: boolean;
  showRemove?: boolean;
  showSwap?: boolean;
  onSwapRequest?: () => void;
  deferred?: boolean;
  onDeferredChange?: (selection: DeferredImageSelection | null) => void;
  helpNote?: string;
  emptyNote?: string;
  emptyHeading?: string;
  disabled?: boolean;
}

export default function ImageField({
  label,
  imageKey = null,
  imageUrl = null,
  originalKey,
  campaignId,
  variant,
  canRemove,
  removeActor,
  removalMode = 'on-save',
  subjectName,
  ownerName,
  onChange,
  onBusyChange,
  editable = true,
  showRemove = true,
  showSwap = false,
  onSwapRequest,
  deferred = false,
  onDeferredChange,
  helpNote,
  emptyNote,
  emptyHeading,
  disabled = false,
}: ImageFieldProps) {
  const [busyMode, setBusyMode] = useState<'uploading' | 'importing' | 'removing' | null>(null);
  const [showActions, setShowActions] = useState(false);
  const [showLinkInput, setShowLinkInput] = useState(false);
  const [linkText, setLinkText] = useState('');
  const [inlineError, setInlineError] = useState<string | null>(null);
  const [isConfirmOpen, setIsConfirmOpen] = useState(false);
  const [isRemoving, setIsRemoving] = useState(false);
  const [deferredPreviewUrl, setDeferredPreviewUrl] = useState<string | null>(null);

  const fileInputRef = useRef<HTMLInputElement>(null);
  const frameRef = useRef<HTMLDivElement>(null);

  const setBusy = (mode: 'uploading' | 'importing' | 'removing' | null) => {
    setBusyMode(mode);
    onBusyChange?.(mode !== null);
  };

  useEffect(() => {
    return () => {
      if (deferredPreviewUrl) {
        URL.revokeObjectURL(deferredPreviewUrl);
      }
    };
  }, [deferredPreviewUrl]);

  useEffect(() => {
    if (!showActions) return;

    const handleKeyDown = (e: KeyboardEvent) => {
      if (e.key === 'Escape') {
        setShowActions(false);
      }
    };

    const handleClickOutside = (e: MouseEvent) => {
      if (frameRef.current && !frameRef.current.contains(e.target as Node)) {
        setShowActions(false);
      }
    };

    document.addEventListener('keydown', handleKeyDown);
    document.addEventListener('mousedown', handleClickOutside);
    return () => {
      document.removeEventListener('keydown', handleKeyDown);
      document.removeEventListener('mousedown', handleClickOutside);
    };
  }, [showActions]);

  const effectiveUrl = deferred && deferredPreviewUrl ? deferredPreviewUrl : imageUrl;
  const hasImage = Boolean(effectiveUrl);

  const trashAriaLabel =
    removeActor === 'owner' && variant === 'portrait'
      ? 'Remover retrato'
      : removeActor === 'dm-moderation'
        ? 'Remover imagem indevida'
        : 'Remover imagem';

  const busyLabel =
    busyMode === 'uploading'
      ? 'Enviando imagem...'
      : busyMode === 'importing'
        ? 'Importando imagem...'
        : 'Removendo imagem...';

  const defaultEmptyHeading =
    variant === 'portrait'
      ? (editable || (showSwap && onSwapRequest))
        ? 'Adicionar Retrato'
        : 'Sem retrato'
      : 'Nenhuma imagem';

  const displayEmptyHeading = emptyHeading || defaultEmptyHeading;

  const defaultEmptySubtitle =
    variant === 'portrait'
      ? (editable || (showSwap && onSwapRequest))
        ? 'Clique para definir'
        : ''
      : editable
        ? 'Clique em Enviar imagem ou importe de um link.'
        : '';

  const handleFileChange = async (e: React.ChangeEvent<HTMLInputElement>) => {
    const file = e.target.files?.[0];
    if (!file) return;

    if (deferred) {
      if (deferredPreviewUrl) {
        URL.revokeObjectURL(deferredPreviewUrl);
      }
      const preview = URL.createObjectURL(file);
      setDeferredPreviewUrl(preview);
      onDeferredChange?.({ kind: 'file', file });
      setInlineError(null);
      if (fileInputRef.current) fileInputRef.current.value = '';
      return;
    }

    setBusy('uploading');
    setInlineError(null);

    try {
      const res = await uploadImage(file, campaignId);
      try {
        await onChange(res.key, res.url);
        const discardKey = uploadKeyToDiscard(originalKey, imageKey);
        if (discardKey) {
          deleteImage(discardKey).catch(() => undefined);
        }
        setShowActions(false);
      } catch (err: unknown) {
        const errorRecord = (err as { response?: { data?: unknown } })?.response?.data;
        const msg = imageErrorMessage(errorRecord);
        setInlineError(msg);
        if (isDefinitiveReject(err)) {
          deleteImage(res.key).catch(() => undefined);
        }
      }
    } catch (uploadErr: unknown) {
      const errorRecord = (uploadErr as { response?: { data?: unknown } })?.response?.data;
      const msg = imageErrorMessage(errorRecord);
      setInlineError(msg);
    } finally {
      setBusy(null);
      if (fileInputRef.current) fileInputRef.current.value = '';
    }
  };

  const handleImportLink = async () => {
    const trimmed = linkText.trim();
    if (!trimmed) return;

    if (deferred) {
      if (deferredPreviewUrl) {
        URL.revokeObjectURL(deferredPreviewUrl);
        setDeferredPreviewUrl(null);
      }
      onDeferredChange?.({ kind: 'link', url: trimmed });
      setInlineError(null);
      setShowLinkInput(false);
      setLinkText('');
      return;
    }

    setBusy('importing');
    setInlineError(null);

    try {
      const res = await importImageFromUrl(trimmed, campaignId);
      try {
        await onChange(res.key, res.url);
        const discardKey = uploadKeyToDiscard(originalKey, imageKey);
        if (discardKey) {
          deleteImage(discardKey).catch(() => undefined);
        }
        setShowActions(false);
        setLinkText('');
        setShowLinkInput(false);
      } catch (err: unknown) {
        const errorRecord = (err as { response?: { data?: unknown } })?.response?.data;
        const msg = imageErrorMessage(errorRecord);
        setInlineError(msg);
        if (isDefinitiveReject(err)) {
          deleteImage(res.key).catch(() => undefined);
        }
      }
    } catch (importErr: unknown) {
      const errorRecord = (importErr as { response?: { data?: unknown } })?.response?.data;
      const msg = imageErrorMessage(errorRecord);
      setInlineError(msg);
    } finally {
      setBusy(null);
    }
  };

  const handleConfirmRemoval = async () => {
    setIsRemoving(true);
    setBusy('removing');

    try {
      if (deferred) {
        if (deferredPreviewUrl) {
          URL.revokeObjectURL(deferredPreviewUrl);
          setDeferredPreviewUrl(null);
        }
        onDeferredChange?.(null);
        toast.success(removalToastMessage({ removeActor, variant, removalMode, subjectName }));
        setIsConfirmOpen(false);
        setShowActions(false);
        setInlineError(null);
        return;
      }

      const discardKey = uploadKeyToDiscard(originalKey, imageKey);
      await onChange(null, null);
      if (discardKey) {
        deleteImage(discardKey).catch(() => undefined);
      }
      toast.success(removalToastMessage({ removeActor, variant, removalMode, subjectName }));
      setIsConfirmOpen(false);
      setShowActions(false);
      setInlineError(null);
    } catch (err: unknown) {
      setIsConfirmOpen(false);
      showApiErrorToast(err);
    } finally {
      setIsRemoving(false);
      setBusy(null);
    }
  };

  const confirmCopy = removalConfirmCopy({
    removeActor,
    variant,
    removalMode,
    subjectName,
    ownerName,
  });

  const isFormRemovalPrepared = removalMode === 'on-save' && Boolean(originalKey) && !imageKey;

  return (
    <div className="space-y-4">
      <div>
        <label className="block text-micro font-sans font-bold uppercase tracking-widest text-on-surface">
          {label}
        </label>
        <p className="text-xs leading-relaxed font-sans text-on-surface-variant mt-0.5">
          PNG, JPEG ou WebP, até 5 MB.
        </p>
      </div>

      <div
        ref={frameRef}
        className="relative"
        onFocus={() => {
          if (hasImage) setShowActions(true);
        }}
      >
        {hasImage ? (
          <button
            type="button"
            aria-label={!editable && onSwapRequest ? 'Abrir edição do retrato' : 'Imagem'}
            aria-expanded={showActions}
            onClick={() => {
              if (!editable && onSwapRequest) {
                onSwapRequest();
              } else if (showSwap) {
                setShowActions((v) => !v);
              }
            }}
            disabled={disabled || busyMode !== null}
            title={
              !editable && onSwapRequest
                ? 'Clique para editar ou ver o retrato'
                : undefined
            }
            className={`block w-full border border-outline-variant/60 rounded-none overflow-hidden text-left ${
              !editable && onSwapRequest
                ? 'cursor-pointer transition-colors hover:border-primary focus:outline-none focus:border-primary'
                : 'cursor-default'
            } ${
              variant === 'portrait' ? 'aspect-[4/5] bg-surface-container-low' : 'h-32 bg-black/60'
            }`}
          >
            <ImageWithFallback
              src={effectiveUrl ?? undefined}
              alt={label}
              className={`w-full h-full ${
                variant === 'portrait' ? 'object-cover' : 'object-contain bg-black/60'
              }`}
            />
          </button>
        ) : (
          <div
            onClick={() => {
              if (showSwap && onSwapRequest && !disabled && busyMode === null) {
                onSwapRequest();
              }
            }}
            role={showSwap && onSwapRequest ? 'button' : undefined}
            tabIndex={showSwap && onSwapRequest ? 0 : undefined}
            onKeyDown={(e) => {
              if (showSwap && onSwapRequest && !disabled && busyMode === null && (e.key === 'Enter' || e.key === ' ')) {
                e.preventDefault();
                onSwapRequest();
              }
            }}
            title={showSwap && onSwapRequest ? 'Clique para adicionar o retrato' : undefined}
            className={`flex flex-col items-center justify-center p-4 border border-outline-variant/60 rounded-none select-none text-center ${
              showSwap && onSwapRequest ? 'cursor-pointer hover:border-primary transition-colors' : ''
            } ${
              variant === 'portrait' ? 'aspect-[4/5] bg-surface-container-low' : 'h-32 w-full bg-black/60'
            }`}
          >
            {variant === 'portrait' ? (
              <UserIcon className="w-8 h-8 opacity-40 text-on-surface-variant mb-2" />
            ) : (
              <ImageIcon className="w-8 h-8 opacity-40 text-on-surface-variant mb-2" />
            )}
            <span className="text-micro font-sans font-bold uppercase tracking-widest text-on-surface">
              {displayEmptyHeading}
            </span>
            {defaultEmptySubtitle && (
              <span className="text-xs font-sans text-on-surface-variant mt-1">
                {defaultEmptySubtitle}
              </span>
            )}
            {isFormRemovalPrepared && (
              <span className="text-xs font-sans text-error mt-2">
                {emptyNote || 'A imagem será apagada ao salvar.'}
              </span>
            )}
            {!isFormRemovalPrepared && emptyNote && (
              <span className="text-xs font-sans text-on-surface-variant mt-2">{emptyNote}</span>
            )}
          </div>
        )}

        {hasImage && showActions && editable && showSwap && (
          <div
            className="absolute top-2 right-2 flex gap-2 z-10 animate-fadeIn"
            onClick={(e) => e.stopPropagation()}
          >
            <button
              type="button"
              onClick={() => onSwapRequest?.()}
              disabled={disabled || busyMode !== null}
              className="w-10 h-10 sm:w-8 sm:h-8 flex items-center justify-center bg-surface-container/90 text-primary border border-primary/40 hover:bg-primary/20 transition-colors cursor-pointer disabled:opacity-50"
              aria-label="Trocar retrato"
              title="Trocar retrato"
            >
              <Pencil className="w-4 h-4" />
            </button>
          </div>
        )}

        {busyMode !== null && (
          <div className="absolute inset-0 bg-surface/70 flex flex-col items-center justify-center gap-2 z-20 backdrop-blur-[1px]">
            <span className="material-symbols-outlined text-2xl animate-spin text-primary">
              progress_activity
            </span>
            <span className="font-sans text-micro font-bold uppercase tracking-tight text-on-surface">
              {busyLabel}
            </span>
          </div>
        )}
      </div>

      {editable && (
        <div className="flex flex-col sm:flex-row gap-2">
          <ActionButton
            type="button"
            variant="outline"
            size="sm"
            hideLabelOnMobile={false}
            icon={Upload}
            disabled={disabled || busyMode !== null}
            onClick={() => fileInputRef.current?.click()}
            className="flex-1"
          >
            Enviar imagem
          </ActionButton>
          <input
            ref={fileInputRef}
            type="file"
            accept="image/png,image/jpeg,image/webp"
            hidden
            disabled={disabled || busyMode !== null}
            onChange={handleFileChange}
          />

          <ActionButton
            type="button"
            variant="outline"
            size="sm"
            hideLabelOnMobile={false}
            icon={LinkIcon}
            aria-expanded={showLinkInput}
            disabled={disabled || busyMode !== null}
            onClick={() => {
              setShowLinkInput((v) => !v);
              setInlineError(null);
            }}
            className={`flex-1 ${showLinkInput ? 'bg-primary/10 border-primary text-primary' : ''}`}
          >
            Importar de link
          </ActionButton>

          {hasImage && canRemove && showRemove && (
            <ActionButton
              type="button"
              variant="outline"
              size="sm"
              hideLabelOnMobile={false}
              icon={Trash2}
              disabled={disabled || busyMode !== null}
              onClick={() => setIsConfirmOpen(true)}
              className="text-error border-error/40 hover:bg-error-container/30 hover:border-error"
            >
              Remover
            </ActionButton>
          )}
        </div>
      )}

      {showLinkInput && editable && (
        <div className="space-y-1.5">
          <div className="flex gap-2 items-center">
            <input
              type="url"
              maxLength={TEXT_LIMITS.LINK}
              value={linkText}
              disabled={disabled || busyMode !== null}
              onChange={(e) => setLinkText(e.target.value)}
              onKeyDown={(e) => {
                if (e.key === 'Enter') {
                  e.preventDefault();
                  handleImportLink();
                }
              }}
              placeholder="Cole o link da imagem (https://...)"
              className={`min-w-0 flex-1 px-3 py-1.5 bg-surface-container border text-sm text-on-surface rounded-none focus:outline-none focus:border-primary disabled:opacity-50 transition-colors ${
                linkText.length >= TEXT_LIMITS.LINK
                  ? '!border-error !text-error'
                  : 'border-outline-variant/60'
              }`}
            />
            <ActionButton
              type="button"
              variant="primary"
              size="sm"
              hideLabelOnMobile={false}
              disabled={disabled || busyMode !== null || linkText.trim().length === 0}
              onClick={handleImportLink}
              className="shrink-0"
            >
              Importar
            </ActionButton>
          </div>
          <div className="flex flex-col sm:flex-row sm:justify-between sm:items-center gap-1 text-xs leading-relaxed text-on-surface-variant font-sans">
            <p className="min-w-0 flex-1 break-words">
              O Chronicles baixa a imagem e guarda uma cópia. O link original não é guardado.
            </p>
            {linkText.length >= TEXT_LIMITS.LINK && (
              <span className="text-micro font-bold text-error tracking-wider uppercase shrink-0">
                {limitReachedLabel(TEXT_LIMITS.LINK)}
              </span>
            )}
          </div>
        </div>
      )}

      {deferred && (
        <p className="text-xs leading-relaxed font-sans text-on-surface-variant">
          A imagem é enviada ao criar a campanha.
        </p>
      )}

      {helpNote && (
        <p className="text-xs leading-relaxed font-sans text-on-surface-variant">{helpNote}</p>
      )}

      {inlineError && (
        <p
          role="alert"
          className="p-2.5 text-xs leading-relaxed break-words max-w-full bg-error-container/20 border border-error/40 text-error font-sans rounded-none"
        >
          {inlineError}
        </p>
      )}

      <ConfirmDeleteModal
        isOpen={isConfirmOpen}
        title={confirmCopy.title}
        description={
          <p className="font-sans text-xs text-on-surface-variant leading-relaxed">
            {confirmCopy.before}
            {confirmCopy.subject && (
              <strong className="font-bold text-on-surface break-words">
                {confirmCopy.subject}
              </strong>
            )}
            {confirmCopy.after}
          </p>
        }
        cancelText="Cancelar"
        confirmText={confirmCopy.confirmText}
        isLoading={isRemoving}
        onClose={() => {
          if (!isRemoving) {
            setIsConfirmOpen(false);
          }
        }}
        onConfirm={handleConfirmRemoval}
      />
    </div>
  );
}
