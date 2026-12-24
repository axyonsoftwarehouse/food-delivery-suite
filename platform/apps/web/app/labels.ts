/** Nomes dos perfis e dos status do pedido nos painéis. O teste `loja/order-status.test.ts` cobra todos os status da API. */
export const labels: Record<string, string> = {
  admin: 'Administração', restaurant: 'Restaurante', kitchen: 'Cozinha', courier: 'Entregas', customer: 'Cliente',
  placed: 'Novo pedido', accepted: 'Aceito', ready: 'Pronto', assigned: 'Atribuído', picked_up: 'Em entrega', served: 'Servido', completed: 'Concluído', delivered: 'Entregue',
  rejected: 'Recusado', cancelled: 'Cancelado', expired: 'Expirado', failed: 'Falha na entrega',
};
