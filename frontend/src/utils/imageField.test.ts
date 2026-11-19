import { test } from 'node:test';
import assert from 'node:assert/strict';
import {
  uploadKeyToDiscard,
  buildImportFromUrlBody,
  imageErrorMessage,
  removalConfirmCopy,
  removalToastMessage,
} from './imageField.ts';

test('uploadKeyToDiscard: descarta apenas se houver chave candidata diferente da original', () => {
  assert.equal(uploadKeyToDiscard('a.png', 'b.png'), 'b.png');
  assert.equal(uploadKeyToDiscard('a.png', 'a.png'), null);
  assert.equal(uploadKeyToDiscard(null, null), null);
  assert.equal(uploadKeyToDiscard(null, 'b.png'), 'b.png');
  assert.equal(uploadKeyToDiscard('a.png', null), null);
});

test('buildImportFromUrlBody: apara espaços e anexa campaignId somente quando não vazia', () => {
  assert.deepEqual(
    buildImportFromUrlBody('  https://x.example/a.png ', 'c1'),
    { url: 'https://x.example/a.png', campaignId: 'c1' },
  );
  assert.deepEqual(
    buildImportFromUrlBody('https://x.example/a.png', undefined),
    { url: 'https://x.example/a.png' },
  );
  assert.deepEqual(
    buildImportFromUrlBody('https://x.example/a.png', '  '),
    { url: 'https://x.example/a.png' },
  );
});

test('imageErrorMessage: prioriza erros de campos de link/imagem, depois detail, depois padrão', () => {
  assert.equal(
    imageErrorMessage({
      errors: { url: 'Informe o link da imagem.' },
      detail: 'Erro de validação nos campos informados',
    }),
    'Informe o link da imagem.',
  );
  assert.equal(
    imageErrorMessage({
      errors: { portraitUrl: 'Retrato inválido.' },
    }),
    'Retrato inválido.',
  );
  assert.equal(
    imageErrorMessage({ detail: 'A imagem deve ter no máximo 5 MB.' }),
    'A imagem deve ter no máximo 5 MB.',
  );
  assert.equal(
    imageErrorMessage(undefined),
    'Não foi possível enviar a imagem. Tente novamente.',
  );
  assert.equal(
    imageErrorMessage({}),
    'Não foi possível enviar a imagem. Tente novamente.',
  );
});

test('removalConfirmCopy: dono do retrato com modo imediato', () => {
  const copy = removalConfirmCopy({
    removeActor: 'owner',
    variant: 'portrait',
    removalMode: 'immediate',
    subjectName: 'Aria',
  });
  assert.equal(copy.title, 'Remover Retrato');
  assert.equal(copy.before, 'O retrato de ');
  assert.equal(copy.subject, 'Aria');
  assert.equal(
    copy.after,
    ' será apagado do servidor. Você pode enviar outro quando quiser. Esta ação não pode ser desfeita.',
  );
  assert.equal(copy.confirmText, 'Remover retrato');
});

test('removalConfirmCopy: moderação do Mestre inclui jogador se fornecido e omite se ausente', () => {
  const withOwner = removalConfirmCopy({
    removeActor: 'dm-moderation',
    subjectName: 'Aria',
    ownerName: 'Bia',
  });
  assert.equal(withOwner.title, 'Remover Imagem');
  assert.equal(withOwner.before, 'A imagem de ');
  assert.equal(withOwner.subject, 'Aria');
  assert.ok(withOwner.after.startsWith(', de Bia será apagada da ficha.'));
  assert.ok(withOwner.after.includes('não recebe aviso da remoção'));
  assert.equal(withOwner.confirmText, 'Remover imagem');

  const withoutOwner = removalConfirmCopy({
    removeActor: 'dm-moderation',
    subjectName: 'Aria',
  });
  assert.ok(withoutOwner.after.startsWith(' será apagada da ficha.'));
});

test('removalConfirmCopy: admin e modo on-save', () => {
  const adminCopy = removalConfirmCopy({
    removeActor: 'admin',
    removalMode: 'immediate',
  });
  assert.equal(adminCopy.title, 'Remover Imagem');
  assert.equal(
    adminCopy.after,
    'Esta imagem será apagada do servidor e retirada de onde está em uso. Esta ação não pode ser desfeita.',
  );
  assert.equal(adminCopy.confirmText, 'Remover imagem');

  const onSaveCopy = removalConfirmCopy({
    removeActor: 'owner',
    variant: 'portrait',
    removalMode: 'on-save',
    subjectName: 'Aria',
  });
  assert.equal(onSaveCopy.title, 'Remover Imagem');
  assert.equal(
    onSaveCopy.after,
    'A imagem será apagada quando você salvar e não poderá ser recuperada.',
  );
  assert.equal(onSaveCopy.confirmText, 'Remover imagem');
});

test('removalToastMessage: gera toasts corretos conforme parâmetros', () => {
  assert.equal(
    removalToastMessage({ removeActor: 'owner', variant: 'portrait', removalMode: 'immediate' }),
    'Retrato removido',
  );
  assert.equal(
    removalToastMessage({ removeActor: 'dm-moderation', subjectName: 'Aria' }),
    'Imagem de Aria removida',
  );
  assert.equal(
    removalToastMessage({ removeActor: 'admin', subjectName: 'Aria' }),
    'Imagem de Aria removida',
  );
  assert.equal(
    removalToastMessage({ removalMode: 'on-save' }),
    'Imagem marcada para remoção. Salve para confirmar.',
  );
  assert.equal(removalToastMessage(), 'Imagem removida');
});
