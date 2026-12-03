package com.colheplus.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.colheplus.dto.LoginRequest;
import com.colheplus.model.Usuario;
import com.colheplus.repository.UsuarioRepository;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:sessiondb;MODE=PostgreSQL;DB_CLOSE_DELAY=-1"
})
@AutoConfigureMockMvc
class SessionLifecycleTest {

    @Autowired
    private AuthService authService;
    @Autowired
    private UsuarioRepository usuarioRepository;
    @Autowired
    private MockMvc mockMvc;

    @Test
    void cadastroGeraHashELoginPersisteSomenteHashDoToken() {
        Usuario usuario = criarUsuario();
        assertTrue(new BCryptPasswordEncoder().matches("senha-teste", usuario.getSenhaHash()));
        String token = logar(usuario, "senha-teste");
        Usuario salvo = usuarioRepository.findById(usuario.getId()).orElseThrow();
        assertNotEquals(token, salvo.getTokenSessao());
        assertEquals(SessionTokens.hash(token), salvo.getTokenSessao());
        assertTrue(salvo.getSessaoExpiraEm().isAfter(Instant.now()));
    }

    @Test
    void loginNaoExpoeHashDaSenhaNemMetadadosDaSessao() throws Exception {
        Usuario usuario = criarUsuario();
        mockMvc.perform(post("/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content(loginJson(usuario, "senha-teste")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.token").isNotEmpty())
                .andExpect(jsonPath("$.usuario.senhaHash").doesNotExist())
                .andExpect(jsonPath("$.usuario.tokenSessao").doesNotExist())
                .andExpect(jsonPath("$.usuario.sessaoExpiraEm").doesNotExist());
    }

    @Test
    void sessaoExpiradaNaoAutorizaAcesso() throws Exception {
        Usuario usuario = criarUsuario();
        String token = logar(usuario, "senha-teste");
        usuario = usuarioRepository.findById(usuario.getId()).orElseThrow();
        usuario.setSessaoExpiraEm(Instant.now().minusSeconds(1));
        usuarioRepository.save(usuario);
        mockMvc.perform(get("/usuarios/me").header("Authorization", "Bearer " + token))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void logoutRevogaSessaoNoServidor() throws Exception {
        Usuario usuario = criarUsuario();
        String token = logar(usuario, "senha-teste");
        mockMvc.perform(post("/auth/logout").header("Authorization", "Bearer " + token))
                .andExpect(status().isNoContent());
        mockMvc.perform(get("/usuarios/me").header("Authorization", "Bearer " + token))
                .andExpect(status().isUnauthorized());
        Usuario salvo = usuarioRepository.findById(usuario.getId()).orElseThrow();
        assertNull(salvo.getTokenSessao());
        assertNull(salvo.getSessaoExpiraEm());
    }

    @Test
    void novoLoginSubstituiTokenAnterior() throws Exception {
        Usuario usuario = criarUsuario();
        String antigo = logar(usuario, "senha-teste");
        String novo = logar(usuario, "senha-teste");
        assertNotEquals(antigo, novo);
        mockMvc.perform(get("/usuarios/me").header("Authorization", "Bearer " + antigo))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/usuarios/me").header("Authorization", "Bearer " + novo))
                .andExpect(status().isOk());
    }

    @Test
    void trocaDeSenhaRevogaSessaoEExigeNovaCredencial() throws Exception {
        Usuario usuario = criarUsuario();
        String token = logar(usuario, "senha-teste");
        mockMvc.perform(put("/usuarios/me").header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"nome\":\"Nome atualizado\",\"senhaHash\":\"nova-senha\"}"))
                .andExpect(status().isOk());
        mockMvc.perform(get("/usuarios/me").header("Authorization", "Bearer " + token))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(post("/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content(loginJson(usuario, "senha-teste")))
                .andExpect(status().isUnauthorized());
        assertFalse(logar(usuario, "nova-senha").isBlank());
    }

    @Test
    void senhaLegadaEmTextoPuroNaoPermiteLogin() throws Exception {
        Usuario usuario = criarUsuario();
        usuario.setSenhaHash("senha-teste");
        usuarioRepository.save(usuario);
        mockMvc.perform(post("/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content(loginJson(usuario, "senha-teste")))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void credenciaisAusentesOuIncorretasNaoGeramErroInterno() throws Exception {
        Usuario usuario = criarUsuario();
        mockMvc.perform(post("/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + usuario.getEmail() + "\"}"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(post("/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content(loginJson(usuario, "senha-incorreta")))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/usuarios/me").header("Authorization", "Bearer adulterado"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void usuarioInativoNaoPodeUsarTokenExistente() throws Exception {
        Usuario usuario = criarUsuario();
        String token = logar(usuario, "senha-teste");
        usuario = usuarioRepository.findById(usuario.getId()).orElseThrow();
        usuario.setAtivo(false);
        usuarioRepository.save(usuario);
        mockMvc.perform(get("/usuarios/me").header("Authorization", "Bearer " + token))
                .andExpect(status().isForbidden());
    }

    private Usuario criarUsuario() {
        Usuario usuario = new Usuario();
        usuario.setNome("Teste de sessão");
        usuario.setEmail(UUID.randomUUID() + "@example.com");
        usuario.setSenhaHash("senha-teste");
        usuario.setPapel("COMPRADOR");
        return authService.cadastrar(usuario);
    }

    private String logar(Usuario usuario, String senha) {
        LoginRequest login = new LoginRequest();
        login.setEmail(usuario.getEmail());
        login.setSenha(senha);
        return authService.login(login).getToken();
    }

    private String loginJson(Usuario usuario, String senha) {
        return "{\"email\":\"" + usuario.getEmail() + "\",\"senha\":\"" + senha + "\"}";
    }
}
