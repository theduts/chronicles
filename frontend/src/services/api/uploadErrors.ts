import axios from 'axios';

/**
 * Só um 4xx (exceto 408) prova que o servidor recusou a requisição sem aplicá-la.
 * 5xx (inclusive 502/503/504 de proxies), timeout, 408 e queda de rede são ambíguos: o backend pode ter
 * concluído o update, então o cliente não deve liberar a imagem (WR-02).
 */
export function isDefinitiveReject(error: unknown): boolean {
  if (!axios.isAxiosError(error) || !error.response) return false;
  const s = error.response.status;
  return s >= 400 && s < 500 && s !== 408;
}
