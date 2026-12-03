/**
 * CAMADA DE API - Colhe+
 *
 * Todas as chamadas ao backend estão centralizadas aqui.
 * Para integrar com o backend real, basta trocar a BASE_URL
 * e garantir que os endpoints batem com os controllers Spring Boot.
 *
 * Endpoints mapeados:
 *  - AuthController:   POST /auth/cadastro, POST /auth/login, GET /termo, POST /auth/aceite
 *  - LoteController:  GET /lotes, POST /lotes, DELETE /lotes/:id, PATCH /lotes/:id/cancelar
 *  - PedidoController: GET /pedidos, POST /pedidos, PATCH /pedidos/:id/cancelar
 *  - AdminController: GET /admin/usuarios, DELETE /admin/usuarios/:id, PATCH /admin/lotes/:id/desativar
 */

const BASE_URL = import.meta.env.VITE_API_URL || "";

// ─── Utilitário de fetch ──────────────────────────────────────────────────────

async function request(method, path, body = null, token = null) {
  const headers = { "Content-Type": "application/json" };
  if (token) headers["Authorization"] = `Bearer ${token}`;

  const options = { method, headers };
  if (body) options.body = JSON.stringify(body);

  let res;
  try {
    res = await fetch(`${BASE_URL}${path}`, options);
  } catch {
    throw new Error("Não foi possível conectar ao backend. Verifique se ele está rodando.");
  }

  if (!res.ok) {
    const error = await parseError(res);
    throw new Error(error);
  }

  if (res.status === 204) return null;
  return res.json();
}

async function parseError(res) {
  const fallback = statusMessage(res.status);
  const contentType = res.headers.get("content-type") || "";

  if (contentType.includes("application/json") || contentType.includes("application/problem+json")) {
    const data = await res.json().catch(() => null);
    const detail = data?.mensagem || data?.message || data?.detail || data?.error || data?.title;
    return `${fallback}: ${detail || "o backend não retornou detalhes."}`;
  }

  const text = await res.text().catch(() => "");
  return `${fallback}${text ? `: ${text}` : "."}`;
}

function statusMessage(status) {
  const messages = {
    400: "Dados inválidos (400)",
    401: "Não autorizado (401)",
    403: "Acesso negado (403)",
    404: "Recurso não encontrado (404)",
    405: "Método não permitido (405)",
    409: "Conflito (409)",
    500: "Erro interno do servidor (500)",
  };
  return messages[status] || `Erro ${status}`;
}

// ─── Auth ─────────────────────────────────────────────────────────────────────

export const authApi = {
  /** POST /auth/cadastro */
  cadastrar: (dados) => request("POST", "/auth/cadastro", dados),

  /** POST /auth/login → retorna { token, usuario } */
  login: (email, senha) => request("POST", "/auth/login", { email, senha }),

  logout: (token) => request("POST", "/auth/logout", null, token),

  /** GET /termo → retorna { id, versao, conteudo, dataPublicacao } */
  getTermo: (token) => request("GET", "/termo", null, token),

  /** POST /auth/aceite → marca termoAceito = true */
  aceitarTermo: (token) => request("POST", "/auth/aceite", null, token),

  /** GET /usuarios/me → perfil do usuário logado */
  getPerfil: (token) => request("GET", "/usuarios/me", null, token),

  /** PUT /usuarios/me → atualiza perfil */
  atualizarPerfil: (dados, token) => request("PUT", "/usuarios/me", dados, token),
};

// ─── Lotes ────────────────────────────────────────────────────────────────────

export const loteApi = {
  /** GET /lotes → lista de lotes abertos (para compradores) */
  listarAbertos: (token) => request("GET", "/lotes", null, token),

  /** GET /lotes/meus → lotes do produtor logado */
  listarMeus: (token) => request("GET", "/lotes/meus", null, token),

  /** POST /lotes → cria lote (produtor) */
  criar: (dados, token) => request("POST", "/lotes", dados, token),

  /** DELETE /lotes/:id → exclui lote */
  excluir: (id, token) => request("DELETE", `/lotes/${id}`, null, token),

  /** PATCH /lotes/:id/cancelar → cancela lote */
  cancelar: (id, token) => request("PATCH", `/lotes/${id}/cancelar`, null, token),
};

// ─── Pedidos ──────────────────────────────────────────────────────────────────

export const pedidoApi = {
  /** GET /pedidos → pedidos do usuário logado */
  listar: (token) => request("GET", "/pedidos", null, token),

  /** POST /pedidos → realiza pedido (comprador) */
  criar: (dados, token) => request("POST", "/pedidos", dados, token),

  /** PATCH /pedidos/:id/cancelar */
  cancelar: (id, token) => request("PATCH", `/pedidos/${id}/cancelar`, null, token),

  /** PATCH /pedidos/:id/retirada */
  confirmarRetirada: (id, codigo, token) => request("PATCH", `/pedidos/${id}/retirada`, { codigo }, token),
};

// ─── Admin ────────────────────────────────────────────────────────────────────

export const adminApi = {
  /** GET /admin/usuarios */
  listarUsuarios: (token) => request("GET", "/admin/usuarios", null, token),

  /** GET /admin/lotes */
  listarLotes: (token) => request("GET", "/admin/lotes", null, token),

  /** DELETE /admin/usuarios/:id */
  excluirUsuario: (id, token) => request("DELETE", `/admin/usuarios/${id}`, null, token),

  /** PATCH /admin/lotes/:id/desativar */
  desativarLote: (id, token) => request("PATCH", `/admin/lotes/${id}/desativar`, null, token),
};
