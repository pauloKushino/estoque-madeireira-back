# Estoque Madeireira — Backend

![CI/CD](https://github.com/pauloKushino/estoque-madeireira-back/actions/workflows/ci-cd.yml/badge.svg)
![Coverage](https://img.shields.io/badge/Coverage_gate-90%25-brightgreen)

API REST para controle de estoque e vendas de uma madeireira, desenvolvida como projeto avaliativo.

## Stack

- Java 21 + Spring Boot 4.1.1
- Spring Data JPA (Hibernate), Bean Validation
- MySQL 8.4 em Docker (docker-compose)
- Flyway (migrations versionadas — `ddl-auto: validate`, nada de `update`)
- Spring Cloud OpenFeign (integração com a API externa ViaCEP)
- SpringDoc OpenAPI (Swagger UI)
- Tratamento global de erros com `@RestControllerAdvice`

## Como rodar

Pré-requisitos: Docker Desktop e Java 21.

```powershell
docker compose up -d          # sobe o MySQL (banco estoque_madeireira, porta 3306)
.\mvnw.cmd spring-boot:run    # sobe a API na porta 8080
```

Documentação interativa (Swagger): http://localhost:8080/swagger-ui.html

As migrations (V1–V5) criam as tabelas e carregam dados de exemplo automaticamente.

## Autenticação (JWT)

A API usa Spring Security com token JWT (HS256). Usuários de teste criados pela migration V5:

| Usuário | Senha | Perfil |
|---|---|---|
| `admin` | `admin123` | ADMIN |
| `user` | `user123` | USER |

1. Faça login para receber o token:

```powershell
curl.exe -s -X POST http://localhost:8080/auth/login -H "Content-Type: application/json" -d '{\"username\":\"admin\",\"senha\":\"admin123\"}'
```

Resposta: `{ "token": "...", "expiraEm": 7200, "username": "admin", "nome": "Administrador", "role": "ADMIN" }` (`expiraEm` em segundos).

2. Envie o token no header `Authorization` das próximas requisições:

```powershell
curl.exe -s http://localhost:8080/auth/me -H "Authorization: Bearer <TOKEN>"
```

Login errado devolve **401**.

### Permissões por perfil

Todas as rotas de negócio exigem token. Sem token (ou com token inválido/expirado), a API devolve **401**. Com token, mas sem o perfil exigido, devolve **403**.

| Endpoint | USER | ADMIN |
|---|:-:|:-:|
| `GET` em `/produtos/**`, `/clientes/**`, `/vendas/**` e `/enderecos/{cep}` | ✅ | ✅ |
| `POST /vendas` (registrar venda) | ✅ | ✅ |
| `POST`, `PUT` e `DELETE` em `/produtos/**` e `/clientes/**` | ❌ 403 | ✅ |
| `GET /auth/me` | ✅ | ✅ |

Rotas públicas: `POST /auth/login`, `GET /health` (responde `{"status":"UP"}`), o Swagger (`/swagger-ui.html`, `/v3/api-docs`) e o preflight `OPTIONS` do CORS. As regras ficam em `security/SecurityConfig.java`.

Exemplo: `user` tentando excluir um produto recebe 403.

```powershell
curl.exe -s -o NUL -w "%{http_code}" -X DELETE http://localhost:8080/produtos/1 -H "Authorization: Bearer <TOKEN_DO_USER>"
```

Variáveis de ambiente: `JWT_SECRET` (mínimo de 32 caracteres; **obrigatório definir em produção**) e `JWT_EXPIRACAO_MINUTOS` (padrão 120) e `CORS_ORIGINS` (URLs do front liberadas, separadas por vírgula; padrão `http://localhost:4200`) e `UPLOAD_DIR` (pasta das imagens dos produtos; padrão `./uploads`; na EC2 use `/home/ubuntu/uploads`, com permissão de escrita para o usuário que roda a API).

## Testes

```powershell
.\mvnw.cmd verify    # testes unitarios + integracao + checagem de cobertura JaCoCo (minimo 90%)
```

- **Unitários** (JUnit 5 + Mockito): `src/test/.../service` e `src/test/.../validation`
- **Integração** (`@SpringBootTest` + MockMvc, H2 com as mesmas migrations do Flyway): `src/test/.../integration`
- Relatório de cobertura: `target/site/jacoco/index.html`

## Teste de carga

Plano do JMeter, como executar, resultados e análise em [`carga/`](carga/README.md).

## Demo

A API ainda não tem deploy público. Para rodar localmente, use `docker compose up -d` e `.\mvnw.cmd spring-boot:run`; o Swagger fica em http://localhost:8080/swagger-ui.html.

Para publicar a API, configure o secret `RAILWAY_TOKEN` e a variável de repositório `DEPLOY_ENABLED=true`.

## Endpoints principais

| Módulo | Endpoints |
|---|---|
| Autenticação | `POST /auth/login` (público), `GET /auth/me` (exige token) |
| Permissões | veja [Permissões por perfil](#permissões-por-perfil): cadastro, edição e exclusão só para ADMIN |
| Produtos | `GET/POST /produtos`, `GET/PUT/DELETE /produtos/{id}`, `GET /produtos/{id}/estoque` |
| Clientes | `GET/POST /clientes`, `GET/PUT/DELETE /clientes/{id}` (com validação de CPF/CNPJ) |
| Vendas | `GET /vendas`, `GET /vendas/{id}`, `POST /vendas` (baixa de estoque em transação atômica) |
| Endereços | `GET /enderecos/{cep}` (integração ViaCEP via OpenFeign) |

Filtros: `GET /produtos?nome=...` e `GET /clientes?nome=...`

### Imagem do produto

| Rota | Quem | O que faz |
|---|---|---|
| `POST /produtos/{id}/imagem` | só ADMIN | Envia (ou troca) a imagem. `multipart/form-data` com o arquivo no campo **`arquivo`** |
| `GET /produtos/{id}/imagem` | qualquer usuário logado | Devolve o arquivo (`image/png` ou `image/jpeg`) |

Regras: só **JPG e PNG** (o formato é conferido pelo conteúdo do arquivo, não pelo nome) e no máximo **2 MB**.

| Situação | Resposta |
|---|---|
| Imagem salva | **200** com o produto atualizado (campo `imagem` com o nome do arquivo) |
| Sem arquivo, não é multipart ou formato inválido | **400** |
| Arquivo maior que 2 MB | **413** |
| Produto inexistente, ou `GET` de produto sem imagem | **404** |

```bash
curl.exe -X POST http://localhost:8080/produtos/1/imagem -H "Authorization: Bearer $TOKEN" -F "arquivo=@foto.png"
```

O arquivo fica na pasta definida por `UPLOAD_DIR` e o banco guarda só o nome gerado (`<uuid>.png`). Trocar a imagem apaga o arquivo antigo.

### Paginação

`GET /produtos`, `GET /clientes` e `GET /vendas` devolvem uma página. Parâmetros opcionais (podem ser combinados com `?nome=`):

| Parâmetro | Exemplo | Padrão |
|---|---|---|
| `page` | `page=0` (começa em 0) | `0` |
| `size` | `size=20` (máximo 100) | `10` |
| `sort` | `sort=precoUnitario,desc` (nome do campo + `asc`/`desc`) | produtos e clientes: `nome`; vendas: `dataVenda,desc` |

```bash
curl "http://localhost:8080/produtos?nome=pinus&page=0&size=5&sort=precoUnitario,desc" -H "Authorization: Bearer $TOKEN"
```

Formato da resposta:

```json
{
  "content": [ { "id": 1, "nome": "Tabua de Pinus 25cm", "...": "..." } ],
  "page": { "size": 5, "number": 0, "totalElements": 12, "totalPages": 3 }
}
```

Um `sort` com campo inexistente (ex.: `sort=preco`) retorna **400**.

## Regras de negócio

- Toda venda valida o estoque de **todos** os itens antes de persistir; se algum produto não tiver quantidade suficiente, a venda inteira é rejeitada (HTTP 422) e nada é debitado.
- Estoque nunca fica negativo (validação no service, trava na entidade e `CHECK` no banco).
- Preço do item é congelado no momento da venda (`precoUnitarioNoMomento`).

## Produção / variáveis de ambiente

Em produção (AWS EC2), a API roda com o perfil **`prod`** (`SPRING_PROFILES_ACTIVE=prod`). Esse perfil lê o [`application-prod.yml`](src/main/resources/application-prod.yml), que sobrescreve o `application.yml` de desenvolvimento.

Tudo que é sensível vem de variável de ambiente **sem valor padrão**. Se faltar alguma obrigatória, a API **não sobe**. O log mostra `Could not resolve placeholder 'NOME_DA_VARIAVEL'`. O modelo com todas as variáveis está em [`.env.example`](.env.example).

| Variável | Obrigatória | Exemplo na EC2 | Para que serve |
|---|:-:|---|---|
| `SPRING_PROFILES_ACTIVE` | ✅ | `prod` | Ativa o `application-prod.yml` |
| `DB_URL` | ✅ | `jdbc:mysql://localhost:3306/estoque_madeireira?createDatabaseIfNotExist=true&useSSL=false&serverTimezone=America/Sao_Paulo&allowPublicKeyRetrieval=true` | Endereço do MySQL |
| `DB_USERNAME` | ✅ | usuário do MySQL da EC2 | Usuário do banco |
| `DB_PASSWORD` | ✅ | senha do MySQL da EC2 | Senha do banco (nada de `root/root` fixo) |
| `JWT_SECRET` | ✅ | resultado de `openssl rand -base64 48` | Assina o token. Mínimo de 32 caracteres; sem ela, a API não sobe |
| `CORS_ORIGINS` | ✅ | `http://<IP-da-EC2>` (sem a porta 80) | Front liberado para chamar a API pelo navegador |
| `UPLOAD_DIR` | ✅ | `/home/ubuntu/uploads` | Pasta das imagens dos produtos (precisa de permissão de escrita) |
| `JWT_EXPIRACAO_MINUTOS` | — | `120` (padrão) | Validade do token |
| `PORT` | — | `8080` (padrão) | Porta da API |

O que o perfil `prod` também faz: `ddl-auto: validate` com o Flyway ligado (as migrations criam as tabelas e os usuários `admin`/`user` na primeira subida), o Swagger continua em `/swagger-ui.html` e os logs ficam enxutos (`WARN` nas bibliotecas, `INFO` na aplicação).

Teste local do perfil `prod`, usando o MySQL do `docker compose` (PowerShell):

```powershell
.\mvnw.cmd package -DskipTests
$env:SPRING_PROFILES_ACTIVE="prod"; $env:DB_URL="jdbc:mysql://localhost:3306/estoque_madeireira?useSSL=false&allowPublicKeyRetrieval=true"
$env:DB_USERNAME="root"; $env:DB_PASSWORD="root"; $env:CORS_ORIGINS="http://localhost:4200"; $env:UPLOAD_DIR="./uploads"
$env:JWT_SECRET="um-segredo-local-qualquer-com-mais-de-32-caracteres"
java -jar target\estoque-madeireira-0.0.1-SNAPSHOT.jar
curl.exe http://localhost:8080/health    # {"status":"UP"}
```

O teste automático `config/ProdProfileTest` confere que essas variáveis não têm padrão e que, sem `JWT_SECRET`, a aplicação não sobe. O serviço systemd e o Apache da EC2 ficam na pasta `deploy/` (PIC-35).

## Estrutura

```
src/main/java/com/pi/estoquemadeireira/
├── config/       (OpenAPI)
├── security/     (Spring Security: JWT, CORS, rotas públicas)
├── controller/   (REST + anotações Swagger)
├── service/      (regras de negócio, @Transactional, logs SLF4J)
├── repository/   (Spring Data JPA)
├── dto/          (Request/Response + mappers manuais)
├── entity/       (JPA)
├── exception/    (@RestControllerAdvice + ApiError padronizado)
├── client/       (Feign: ViaCEP)
└── validation/   (@CpfCnpj customizado)
src/main/resources/db/migration/  (Flyway V1–V4)
```

## Frontend

Interface Angular 19 em repositório separado:
https://github.com/pauloKushino/estoque-madeireira-front