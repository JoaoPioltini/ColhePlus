package com.colheplus.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.colheplus.dto.LoginRequest;
import com.colheplus.model.Lote;
import com.colheplus.model.Pedido;
import com.colheplus.model.Usuario;
import com.colheplus.repository.LoteRepository;
import com.colheplus.repository.PedidoRepository;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:concurrencydb;MODE=PostgreSQL;DB_CLOSE_DELAY=-1;LOCK_TIMEOUT=10000"
})
class PedidoConcurrencyTest {

    @Autowired
    private PedidoService pedidoService;
    @Autowired
    private AuthService authService;
    @Autowired
    private LoteService loteService;
    @Autowired
    private LoteRepository loteRepository;
    @Autowired
    private PedidoRepository pedidoRepository;
    @Autowired
    private PlatformTransactionManager transactionManager;

    @Test
    void pedidosSimultaneosNaoPodemUltrapassarSaldo() throws Exception {
        Lote lote = criarLote();
        String comprador1 = criarUsuario("COMPRADOR");
        String comprador2 = criarUsuario("COMPRADOR");
        CountDownLatch prontos = new CountDownLatch(2);
        CountDownLatch iniciar = new CountDownLatch(1);
        try (var executor = Executors.newFixedThreadPool(2)) {
            var primeiro = executor.submit(() -> tentarComprar(lote.getId(), comprador1, prontos, iniciar));
            var segundo = executor.submit(() -> tentarComprar(lote.getId(), comprador2, prontos, iniciar));
            assertTrue(prontos.await(5, TimeUnit.SECONDS));
            iniciar.countDown();
            int aprovados = (primeiro.get(10, TimeUnit.SECONDS) ? 1 : 0)
                    + (segundo.get(10, TimeUnit.SECONDS) ? 1 : 0);
            assertEquals(1, aprovados);
        } finally {
            iniciar.countDown();
        }
        assertEquals(1, pedidoRepository.findByLoteId(lote.getId()).size());
        assertEquals(60.0, loteRepository.findById(lote.getId()).orElseThrow().getVolumeAgrupado());
    }

    @Test
    void pedidoEsperaLiberacaoDoBloqueioDoLote() throws Exception {
        Lote lote = criarLote();
        String comprador = criarUsuario("COMPRADOR");
        CountDownLatch iniciado = new CountDownLatch(1);
        try (var executor = Executors.newSingleThreadExecutor()) {
            var transacao = new TransactionTemplate(transactionManager);
            var futuro = transacao.execute(status -> {
                loteRepository.findByIdForUpdate(lote.getId()).orElseThrow();
                var pedido = executor.submit(() -> {
                    iniciado.countDown();
                    return pedidoService.criarPedido(pedido(lote.getId(), 60), comprador);
                });
                try {
                    assertTrue(iniciado.await(5, TimeUnit.SECONDS));
                    assertThrows(TimeoutException.class, () -> pedido.get(200, TimeUnit.MILLISECONDS));
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    throw new IllegalStateException(e);
                }
                return pedido;
            });
            assertEquals(60.0, futuro.get(10, TimeUnit.SECONDS).getQuantidadeKg());
        }
    }

    @Test
    void falhaNaAtivacaoRevertePedidoEVolumeDoLote() {
        Lote lote = criarLote();
        lote.setProdutorId(Long.MAX_VALUE);
        loteRepository.save(lote);
        String comprador = criarUsuario("COMPRADOR");
        assertThrows(ResponseStatusException.class,
                () -> pedidoService.criarPedido(pedido(lote.getId(), 100), comprador));
        assertTrue(pedidoRepository.findByLoteId(lote.getId()).isEmpty());
        Lote atualizado = loteRepository.findById(lote.getId()).orElseThrow();
        assertEquals(0.0, atualizado.getVolumeAgrupado());
        assertEquals("ABERTO", atualizado.getStatus());
    }

    private boolean tentarComprar(Long loteId, String comprador,
            CountDownLatch prontos, CountDownLatch iniciar) throws InterruptedException {
        prontos.countDown();
        assertTrue(iniciar.await(5, TimeUnit.SECONDS));
        try {
            pedidoService.criarPedido(pedido(loteId, 60), comprador);
            return true;
        } catch (ResponseStatusException e) {
            assertEquals(HttpStatus.BAD_REQUEST, e.getStatusCode());
            return false;
        }
    }

    private Lote criarLote() {
        Lote lote = new Lote();
        lote.setProduto("Tomate");
        lote.setVolumeDisponivelKg(100.0);
        lote.setVolumeMinimoViavelKg(100.0);
        lote.setPrecoPorKg(2.0);
        return loteService.criarLote(lote, criarUsuario("PRODUTOR"));
    }

    private Pedido pedido(Long loteId, double quantidade) {
        Pedido pedido = new Pedido();
        pedido.setLoteId(loteId);
        pedido.setQuantidadeKg(quantidade);
        return pedido;
    }

    private String criarUsuario(String papel) {
        Usuario usuario = new Usuario();
        usuario.setNome("Teste de concorrência");
        usuario.setEmail(UUID.randomUUID() + "@example.com");
        usuario.setSenhaHash("senha-teste");
        usuario.setPapel(papel);
        usuario.setLatitude(-23.55);
        usuario.setLongitude(-46.63);
        authService.cadastrar(usuario);
        LoginRequest login = new LoginRequest();
        login.setEmail(usuario.getEmail());
        login.setSenha("senha-teste");
        String token = "Bearer " + authService.login(login).getToken();
        authService.aceitarTermo(token);
        return token;
    }
}
