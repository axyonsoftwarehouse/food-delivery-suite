/**
 * Lista que a conta não tem permissão de ver (403) vale como vazia. A entrada carrega tudo de uma vez: sem
 * isto, uma conta sem "Ver pedidos" fazia login e voltava para /entrar. Qualquer outro erro continua erro.
 */
export async function emptyWhenForbidden<T>(request: Promise<T[]>): Promise<T[]> {
  try { return await request; }
  catch (error) {
    if ((error as { status?: number } | null)?.status === 403) return [];
    throw error;
  }
}
