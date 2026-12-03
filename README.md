# Colhe+

Projeto acadêmico de uma plataforma que conecta produtores agrícolas e compradores. Pedidos de diferentes compradores somam volume em um lote; quando o mínimo definido pelo produtor é atingido, o lote é ativado e seus pedidos são aceitos.

A proposta é estudar a viabilidade de agrupar pequenas demandas. O repositório não demonstra redução de desperdício ou aumento de rentabilidade medidos em operação comercial.

## Funcionalidades implementadas

- Cadastro de produtores e compradores, login, logout e aceite versionado de termos.
- Controle de acesso por perfil: produtor, comprador e administrador.
- Criação, listagem e cancelamento de lotes; listagem de lotes próprios do produtor.
- Criação e cancelamento de pedidos, limite de volume disponível e ativação pelo volume mínimo.
- Entrega com validação de raio geográfico ou retirada, com código de confirmação.
- Administração de usuários e desativação de lotes.
- Edição de perfil e senha.
- Frontend React integrado à API e empacotado no JAR do Spring Boot.

### Consistência dos pedidos

A criação de um pedido executa leitura, validação de saldo e gravações na mesma transação. Um bloqueio pessimista da linha do lote (`PESSIMISTIC_WRITE`) serializa alterações concorrentes nesse lote. Assim, uma segunda compra valida o saldo depois da conclusão da primeira.

Cancelamento de pedidos, confirmação de retirada, cancelamento/desativação/exclusão de lotes também seguem o bloqueio do lote. A autenticação ocorre antes de adquirir esse bloqueio para manter uma ordem consistente de aquisição de locks. Uma falha na ativação reverte as gravações da transação.

Os testes simulam duas compras simultâneas de 60 kg para um lote de 100 kg e verificam que somente uma é aprovada. Há testes de espera pelo bloqueio e rollback quando a ativação falha. A suíte usa H2 em modo PostgreSQL; isso não substitui testes no PostgreSQL de produção nem testes de carga.

## Tecnologias

| Área | Tecnologias |
| --- | --- |
| Backend | Java 21, Spring Boot 3.2.5, Spring Web, Spring Data JPA, Bean Validation |
| Autenticação | BCrypt para senhas e tokens opacos com hash SHA-256 e expiração |
| Frontend | React 18, JavaScript, Vite, Tailwind CSS |
| Dados | PostgreSQL 16; H2 nos testes |
| Qualidade | JUnit 5, MockMvc, Checkstyle |
| Build e automação | Maven, Docker Compose, GitHub Actions |
| Deploy configurado | EC2 via SSH, PostgreSQL em Docker, Nginx como proxy |

## Executar localmente

Pré-requisitos: Git, JDK **21**, Maven e Docker com Docker Compose. Para executar o frontend separadamente, use Node.js 20 e npm. O build Maven instala versões locais de Node/npm para compilar o frontend.

```bash
git clone https://github.com/JoaoPioltini/ColhePlus.git
cd ColhePlus
docker compose up -d postgres
mvn spring-boot:run
```

API: `http://localhost:8080`. O Compose configura PostgreSQL na porta `5432`, banco/usuário/senha `colheplus`. Essas credenciais são para desenvolvimento local.

Em outro terminal:

```bash
cd colhe-plus
npm ci
npm run dev
```

Frontend: `http://localhost:5173`. Se necessário, configure `VITE_API_URL=http://localhost:8080` em `colhe-plus/.env.local`.

Para executar a aplicação empacotada, incluindo o frontend:

```bash
mvn clean package
java -jar target/colheplus-1.0.jar
```

Nesse modo, abra `http://localhost:8080`. O JAR é gerado pelo Maven; não existe imagem Docker da aplicação neste repositório. O `compose.yaml` contém somente o banco.

## Configuração

| Variável | Padrão | Uso |
| --- | --- | --- |
| `SPRING_DATASOURCE_URL` | `jdbc:postgresql://localhost:5432/colheplus` | Conexão PostgreSQL |
| `SPRING_DATASOURCE_USERNAME` | `colheplus` | Usuário do banco |
| `SPRING_DATASOURCE_PASSWORD` | `colheplus` | Senha do banco |
| `SESSION_TTL` | `PT8H` | Validade absoluta da sessão, em duração ISO-8601 positiva |
| `VITE_API_URL` | vazio | URL da API, aplicada ao build do frontend |

Exemplo: `SESSION_TTL=PT2H mvn spring-boot:run` limita novas sessões a duas horas. Não use as credenciais locais em uma implantação pública.

## Autenticação e sessões

1. Cadastre com `POST /auth/cadastro`. O contrato atual recebe a senha no campo `senhaHash`; apesar do nome, envie a senha original **apenas via HTTPS em ambiente público**. O servidor aplica BCrypt.
2. Faça login com `POST /auth/login`, enviando `email` e `senha`.
3. Use o token retornado no cabeçalho `Authorization: Bearer <token>`.
4. Consulte e aceite a versão vigente dos termos antes das operações que exigem aceite.
5. Encerre com `POST /auth/logout`.

Os tokens têm 256 bits aleatórios e validade absoluta, sem renovação automática. O banco guarda somente seu hash SHA-256, sem expor hash da senha, hash do token ou vencimento no JSON de usuário. Existe uma sessão por usuário: um novo login substitui a anterior. Logout e troca de senha revogam a sessão; depois de trocar a senha é necessário entrar novamente.

O frontend confirma a sessão ao recarregar. O logout limpa os dados locais mesmo quando a rede falha; nessa situação, a revogação no servidor não é garantida e o token continua sujeito à sua expiração.

### Compatibilidade com dados anteriores

- Sessões emitidas antes dessa implementação deixam de ser válidas; os usuários precisam entrar novamente.
- O login **não aceita senha persistida em texto puro**. Cadastros novos já recebem BCrypt.
- Antes de atualizar um banco legado, faça backup e identifique as contas com senhas fora do formato BCrypt. Migre essas credenciais com uma ferramenta de manutenção controlada usando BCrypt, ou estabeleça um fluxo de redefinição. Não remova o bloqueio de senhas em texto puro como solução.
- Não há recuperação de senha implementada na aplicação. Esta alteração não executa uma migração automática de credenciais em produção.
- O campo de expiração é criado pelo mecanismo atual de atualização de esquema do Hibernate. Para uma implantação real, substitua `ddl-auto=update` por migrações versionadas e revisadas.

## Principais endpoints

| Método e rota | Finalidade |
| --- | --- |
| `POST /auth/cadastro`, `POST /auth/login`, `POST /auth/logout` | Cadastro e sessão |
| `GET /termo`, `POST /auth/aceite` | Termos de responsabilidade |
| `GET /usuarios/me`, `PUT /usuarios/me` | Perfil |
| `GET /lotes`, `GET /lotes/meus`, `POST /lotes` | Consultar e criar lotes |
| `DELETE /lotes/{id}`, `PATCH /lotes/{id}/cancelar` | Alterar lotes próprios |
| `GET /pedidos`, `POST /pedidos` | Consultar e criar pedidos |
| `PATCH /pedidos/{id}/cancelar`, `PATCH /pedidos/{id}/retirada` | Cancelar pedido ou confirmar retirada |
| `GET /admin/usuarios`, `DELETE /admin/usuarios/{id}` | Administração de usuários |
| `GET /admin/lotes`, `PATCH /admin/lotes/{id}/desativar` | Administração de lotes |

A presença de uma rota não significa acesso público: o servidor verifica sessão, perfil, propriedade do recurso e aceite dos termos conforme a operação.

## Testes e qualidade

Com Java 21 ativo:

```bash
mvn checkstyle:check
mvn clean verify
```

`verify` compila o frontend, empacota o backend e executa a suíte. Os testes usam banco H2 em memória e não exigem Docker. Incluem fluxos HTTP de autenticação, permissões, lotes, pedidos, entrega e retirada, além de concorrência, rollback e ciclo de sessão.

Para executar os testes adicionados separadamente:

```bash
mvn -Dtest=PedidoConcurrencyTest test
mvn -Dtest=SessionLifecycleTest test
```

## CI e deploy

- O workflow `CI Colhe+` valida pushes e PRs destinados a `main` ou `dev`: Checkstyle, build e testes.
- Depois do job `build` aprovado, somente um **push na `main`** pode chamar o workflow reutilizável de CD.
- PRs não executam deploy. Falha na validação impede a publicação.
- O script remoto recebe o SHA do commit validado e faz checkout desse SHA, em vez de usar cegamente a ponta atual da branch.
- Os deploys para EC2 são serializados. O script instala/verifica Docker, inicia PostgreSQL, compila o JAR, inicia o processo Java e configura Nginx.

Secrets necessários no GitHub: `EC2_HOST` e `EC2_SSH_KEY`. A configuração pressupõe usuário SSH `ubuntu`, repositório em `~/ColhePlus` e Maven/Java 21 disponíveis no servidor.

A existência do workflow não comprova que uma instância esteja ativa. Não há endpoint público de demonstração documentado. O script ainda não oferece rollback automatizado, publicação sem indisponibilidade ou um health check HTTP; verificar que o processo Java existe é uma checagem mais limitada. O Nginx configurado no repositório atende HTTP; HTTPS precisa ser provisionado antes de exposição pública.

## Limitações e próximos passos

- Projeto acadêmico em evolução, sem demonstração de escala, operação comercial ou métricas de impacto.
- Não há pagamento integrado, recuperação de senha, MFA nem limitação de tentativas de login.
- O frontend mantém o token em `localStorage`, com exposição a XSS; cookies HttpOnly e uma política de segurança de conteúdo exigem trabalho adicional.
- Não há suíte automatizada de interface do frontend, monitoramento centralizado ou testes de carga.
- Os valores monetários usam `Double`; cálculos financeiros reais precisam de uma representação decimal adequada.
- Evoluir migrações de banco, documentação OpenAPI e validações de entrada continua sendo trabalho futuro.

## Estrutura

```text
.github/workflows/    CI e CD
colhe-plus/          Frontend React/Vite
src/main/java/       Controllers, serviços, modelos, DTOs e repositórios
src/test/java/       Testes de integração e concorrência
compose.yaml         PostgreSQL local
pom.xml              Build integrado
```

## Licença

MIT. Consulte [LICENSE](LICENSE).
