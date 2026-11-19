# 12-12-SUMMARY: Ficha do Personagem - Retrato Desacoplado da Ficha e Fluxo de Revisão

## Visão Geral
Conclusão do plano **12-12-PLAN.md**, que desacoplou completamente o retrato do personagem do ciclo de vida da ficha e do fluxo de aprovação/revisão pelo Mestre (D-01), eliminando fallbacks base64/FileReader e permitindo troca/remoção direta via `ImageField`.

## Mudanças Realizadas

### 1. `frontend/src/hooks/useCharacterMutations.ts`
- Adicionada a função exportada `removeCharacterPortrait(id: string): Promise<void>` apontando para `DELETE /api/characters/{id}/portrait`.
- Excluído o campo `portraitUrl` de todos os payloads de mutação da ficha:
  - `updateCharacter`
  - `submitCharacterReview`
  - `levelUpCharacter`
- Assegurado que apenas a rota direta (`PUT /api/characters/{id}/portrait` ou a criação inicial via `CharacterCreateDTO.portraitKey`) altera o retrato.

### 2. `frontend/src/components/ImageField.tsx`
- Adicionadas as propriedades opcionais `editable?: boolean` (default `true`) e `onSwapRequest?: () => void`.
- Quando `editable === false`:
  - Se houver imagem, exibe miniatura estática com badge de visualização em tela cheia e, se `showSwap && onSwapRequest`, botão de troca (lápis) que invoca `onSwapRequest`.
  - Se não houver imagem, o container é clicável para acionar `onSwapRequest` (se definido) ou exibe "Sem imagem".

### 3. `frontend/src/components/CharacterEditorView.tsx`
- **Bloco da Ficha (Sheet):**
  - Substituído o bloco de imagem anterior por `ImageField` com `variant="portrait"`, `editable={false}`, `removalMode="immediate"` e `title="Clique para ver as ações do retrato"`.
  - Configurado atores e permissões de remoção:
    - Dono: `isOwner`, `canRemove={true}`, `showSwap={true}`.
    - Moderação de DM: `isDmModeration`, `removeActor="dm-moderation"`, `ownerName={ownerDisplayName}`.
    - Administrador: `isAdminModeration`, `removeActor="admin"`.
  - Tratamento de erro 403/404 na remoção imediata exibindo toast amigável e invalidando queries de personagens.
- **Modal "Editar Retrato":**
  - Substituídos os inputs manuais de link de rede e upload com FileReader/base64 por `ImageField` com `variant="portrait"`, `editable={true}`, `showRemove={false}` e nota explicativa para novos personagens.
  - Para personagens existentes, o `onChange` chama `updateCharacterPortrait(editedChar.id, key)`.
  - Para novos personagens, o descarte de upload não persistido é executado caso o modal seja fechado sem salvar.
  - Substituído o botão por "Concluir" com indicador de ocupado (`portraitBusy`).
- **Limpeza de Código Antigo:**
  - Removidos estados obsoletos `customPortrait`, `showPortraitSelector`, `modalPortraitUrl`, `portraitError` e ref `fileInputRef`.
  - Removido fallback `pendingChanges.portraitUrl` no carregamento de personagens para o Mestre e para o jogador.

## Verificações e Evals
- **Negative Grep:**
  - `FileReader|readAsDataURL|pendingChanges\.portraitUrl` em `CharacterEditorView.tsx` -> 0 ocorrências.
- **Strings Obrigatórias:**
  - "Concluir", "O retrato é salvo junto com o personagem.", "Clique para ver as ações do retrato" presentes em `CharacterEditorView.tsx`.
- **Tipografia (Regra 25):**
  - 0 ocorrências de combinações proibidas de classes tipográficas.
- **Suíte de Testes:**
  - `npm --prefix frontend run test`: 31/31 testes passando.
  - `npm --prefix frontend run lint`: 0 erros (`tsc --noEmit`).
  - `npm --prefix frontend run build`: build limpo com Vite.
  - Backend: `CharacterPortraitControllerTest` (13) + `PortraitRemovalAuthorizationTest` (11) = 24/24 testes passando.
