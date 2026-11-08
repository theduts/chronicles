// Espelha MediaAssetService.STORAGE_KEY_PATTERN: só keys geradas pelo nosso upload.
const STORAGE_KEY_PATTERN = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}\.(png|jpg)$/;

const stripQuery = (url: string) => url.split(/[?#]/)[0];
const stripTrailingSlashes = (url: string) => url.replace(/\/+$/, '');

/**
 * Extrai a key de uma URL pública do nosso storage (MediaUrlBuilder: `<base>/<key>`).
 * Devolve null para qualquer outra coisa: links externos, data URLs, outro bucket ou path extra,
 * porque o nome do arquivo sozinho não prova que o asset é nosso nem que ninguém mais o usa.
 */
export function mediaKeyFromUrl(url: string | null | undefined, publicBaseUrl: string | null | undefined): string | null {
  if (!url || !publicBaseUrl) return null;
  const base = stripTrailingSlashes(publicBaseUrl);
  const clean = stripQuery(url);
  if (!base || !clean.startsWith(`${base}/`)) return null;
  const key = clean.slice(base.length + 1);
  return STORAGE_KEY_PATTERN.test(key) ? key : null;
}

/**
 * Decide se a key pode ser liberada: só quando se conhece TODAS as outras URLs de imagem em uso
 * (`otherUrls` null = alguma fonte não está carregada = "não sei") e nenhuma delas aponta para a mesma key.
 * Fail-safe: na dúvida não libera (melhor vazar cota que apagar imagem em uso).
 */
export function canReleaseKey(
  key: string | null | undefined,
  otherUrls: ReadonlyArray<string | null | undefined> | null,
  keyOf: (url: string | null | undefined) => string | null,
): boolean {
  if (!key || otherUrls === null) return false;
  return !otherUrls.some((url) => keyOf(url) === key);
}

/** Deduz a base pública a partir da resposta do upload (`url` = `<base>/<key>`). */
export function publicBaseFromUpload(url: string | null | undefined, key: string | null | undefined): string | null {
  if (!url || !key) return null;
  const clean = stripQuery(url);
  return clean.endsWith(`/${key}`) ? clean.slice(0, -(key.length + 1)) : null;
}
