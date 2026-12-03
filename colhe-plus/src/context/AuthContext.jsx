/**
 * AuthContext - Gerencia o estado de autenticação global da SPA
 *
 * Disponibiliza:
 *  - usuario: objeto com dados do usuário logado (ou null)
 *  - token: token opaco para chamadas autenticadas
 *  - login(email, senha): autentica e redireciona
 *  - logout(): limpa sessão
 *  - loading: booleano enquanto verifica sessão inicial
 */

import { createContext, useContext, useState, useEffect, useCallback } from "react";
import { authApi } from "../api/api";

const AuthContext = createContext(null);

export function AuthProvider({ children }) {
  const [usuario, setUsuario] = useState(null);
  const [token, setToken] = useState(null);
  const [loading, setLoading] = useState(true);

  // Confirma a validade da sessão no servidor ao restaurar a SPA.
  useEffect(() => {
    let active = true;
    const storedToken = localStorage.getItem("colhe_token");
    async function restore() {
      try {
        if (storedToken) {
          const perfil = await authApi.getPerfil(storedToken);
          if (active && localStorage.getItem("colhe_token") === storedToken) {
            setToken(storedToken);
            setUsuario(perfil);
            localStorage.setItem("colhe_usuario", JSON.stringify(perfil));
          }
        }
      } catch {
        if (active && localStorage.getItem("colhe_token") === storedToken) {
          localStorage.removeItem("colhe_token");
          localStorage.removeItem("colhe_usuario");
        }
      } finally {
        if (active) setLoading(false);
      }
    }
    restore();
    return () => { active = false; };
  }, []);

  const login = useCallback(async (email, senha) => {
    const data = await authApi.login(email, senha);
    // Backend retorna: { token: "...", usuario: { id, nome, papel, termoAceito, ... } }
    setToken(data.token);
    setUsuario(data.usuario);
    localStorage.setItem("colhe_token", data.token);
    localStorage.setItem("colhe_usuario", JSON.stringify(data.usuario));
    return data.usuario;
  }, []);

  const logout = useCallback(async () => {
    const currentToken = token || localStorage.getItem("colhe_token");
    setToken(null);
    setUsuario(null);
    localStorage.removeItem("colhe_token");
    localStorage.removeItem("colhe_usuario");
    if (currentToken) {
      try {
        await authApi.logout(currentToken);
      } catch {
        // A sessão pode estar expirada; a saída local deve funcionar mesmo sem rede.
      }
    }
  }, [token]);

  const atualizarUsuario = useCallback((novosDados) => {
    const atualizado = { ...usuario, ...novosDados };
    setUsuario(atualizado);
    localStorage.setItem("colhe_usuario", JSON.stringify(atualizado));
  }, [usuario]);

  return (
    <AuthContext.Provider value={{ usuario, token, loading, login, logout, atualizarUsuario }}>
      {children}
    </AuthContext.Provider>
  );
}

export function useAuth() {
  const ctx = useContext(AuthContext);
  if (!ctx) throw new Error("useAuth deve ser usado dentro de AuthProvider");
  return ctx;
}
