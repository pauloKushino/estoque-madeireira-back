# Deploy na AWS EC2

Passo a passo para refazer, do zero, o deploy que roda hoje na EC2 do projeto: a **API** (este repositório) como serviço do systemd e o **front** ([estoque-madeireira-front](https://github.com/pauloKushino/estoque-madeireira-front)) servido pelo Apache, tudo na mesma máquina, com o MySQL local.

```
Navegador ──► http://SEU_IP        (porta 80)   Apache ──► /var/www/estoque-madeireira (front Angular)
          └─► http://SEU_IP:8080   (porta 8080) systemd ──► java -jar estoque-madeireira.jar ──► MySQL (localhost:3306)
```

Nos comandos abaixo, troque `SEU_IP` pelo Elastic IP da EC2 e `chave.pem` pelo caminho da sua chave SSH.

## Arquivos desta pasta

| Arquivo | Vai para (na EC2) | O que é |
|---|---|---|
| [`estoque-madeireira.service`](estoque-madeireira.service) | `/etc/systemd/system/estoque-madeireira.service` | Serviço que sobe a API no boot e reinicia se ela cair |
| [`estoque-madeireira.env.example`](estoque-madeireira.env.example) | `/etc/estoque-madeireira.env` | Modelo das variáveis da API. **Só valores falsos**: os reais ficam só na EC2 |
| [`apache/estoque-madeireira.conf`](apache/estoque-madeireira.conf) | `/etc/apache2/sites-available/estoque-madeireira.conf` | Site do front no Apache (porta 80) |

## 1. Requisitos da EC2

- **Ubuntu 26.04 LTS** (é o que está na EC2 hoje).
- **Elastic IP** associado, para o IP não mudar quando a máquina reinicia.
- **Security Group** com estas portas de entrada liberadas:

| Porta | Para quê |
|---|---|
| 22 | SSH (de preferência só do seu IP) |
| 80 | Front (Apache) |
| 8080 | API (o front chama a API direto nessa porta) |

A porta 3306 (MySQL) **não** é aberta: o banco só é acessado de dentro da própria EC2.

Entrar na máquina:

```bash
ssh -i chave.pem ubuntu@SEU_IP
```

## 2. Instalação (uma vez só)

### 2.1 Swap de 1 GB

A instância tem pouca memória. Sem swap, o Java e o MySQL juntos podem travar a máquina.

```bash
sudo fallocate -l 1G /swapfile
sudo chmod 600 /swapfile
sudo mkswap /swapfile
sudo swapon /swapfile
echo '/swapfile none swap sw 0 0' | sudo tee -a /etc/fstab   # mantém o swap depois de reiniciar
swapon --show
```

### 2.2 Pacotes: MySQL 8.4, Java 21 e Apache 2.4

```bash
sudo apt update
sudo apt install -y mysql-server openjdk-21-jre-headless apache2
sudo a2enmod rewrite
sudo systemctl restart apache2
```

Conferir as versões:

```bash
mysql --version      # 8.4.x
java -version        # openjdk 21
apache2 -v           # Apache/2.4.x
```

### 2.3 Banco e usuário do MySQL

O usuário `estoque` só tem acesso ao banco `estoque_madeireira` (nada de usar o `root` na aplicação). Troque `TROQUE_AQUI` por uma senha forte, e use a mesma senha no `DB_PASSWORD` do passo 3.2.

```bash
sudo mysql
```

```sql
CREATE DATABASE estoque_madeireira;
CREATE USER 'estoque'@'localhost' IDENTIFIED BY 'TROQUE_AQUI';
GRANT ALL PRIVILEGES ON estoque_madeireira.* TO 'estoque'@'localhost';
FLUSH PRIVILEGES;
EXIT;
```

As tabelas **não** são criadas à mão: o Flyway roda as migrations na primeira subida da API e já cria os usuários `admin` e `user`.

### 2.4 Pastas da API e das imagens

```bash
mkdir -p /home/ubuntu/app /home/ubuntu/uploads
```

`/home/ubuntu/uploads` guarda as imagens dos produtos (`UPLOAD_DIR`). Como a API roda com o usuário `ubuntu`, ele precisa poder escrever nela (com o `mkdir` acima, já pode).

## 3. API

### 3.1 Gerar o jar e mandar para a EC2

No seu computador, na raiz deste repositório:

```powershell
.\mvnw.cmd -DskipTests package
scp -i chave.pem target\estoque-madeireira-0.0.1-SNAPSHOT.jar ubuntu@SEU_IP:/home/ubuntu/app/estoque-madeireira.jar
```

(No Linux ou Mac: `./mvnw -DskipTests package` e o caminho com `/`.)

O jar vai com o nome fixo `estoque-madeireira.jar`, que é o nome que o serviço procura.

### 3.2 Variáveis de ambiente

Mande o modelo e o serviço para a EC2:

```powershell
scp -i chave.pem deploy\estoque-madeireira.env.example deploy\estoque-madeireira.service ubuntu@SEU_IP:/tmp/
```

Na EC2, crie o arquivo real **fora** do repositório:

```bash
sudo cp /tmp/estoque-madeireira.env.example /etc/estoque-madeireira.env
sudo nano /etc/estoque-madeireira.env        # troque TROQUE_AQUI e SEU_IP pelos valores reais
sudo chown root:root /etc/estoque-madeireira.env
sudo chmod 600 /etc/estoque-madeireira.env   # só o root lê (tem senha e segredo do JWT)
```

Para gerar o `JWT_SECRET`:

```bash
openssl rand -base64 48
```

O que cada variável faz está no [README principal](../README.md#produção--variáveis-de-ambiente). Se faltar uma obrigatória, a API não sobe e o log mostra `Could not resolve placeholder`.

### 3.3 Serviço do systemd

```bash
sudo cp /tmp/estoque-madeireira.service /etc/systemd/system/
sudo systemctl daemon-reload
sudo systemctl enable --now estoque-madeireira   # liga no boot e já sobe agora
systemctl status estoque-madeireira
```

A primeira subida demora um pouco (o Flyway cria as tabelas).

### 3.4 Atualizar a API depois

Gere o jar de novo, faça o mesmo `scp` do passo 3.1 e, na EC2:

```bash
sudo systemctl restart estoque-madeireira
```

## 4. Front

### 4.1 Gerar o build

No seu computador, no repositório do front. O endereço da API em produção fica em `src/environments/environment.production.ts` (`apiUrl: 'http://SEU_IP:8080'`): confira antes de gerar o build.

```powershell
npm ci
npx ng build --configuration production
```

O resultado sai em `dist/estoque-madeireira-front/browser/`.

### 4.2 Copiar para a EC2

```powershell
scp -i chave.pem -r dist\estoque-madeireira-front\browser ubuntu@SEU_IP:/tmp/front
```

Na EC2:

```bash
sudo mkdir -p /var/www/estoque-madeireira
sudo rm -rf /var/www/estoque-madeireira/*
sudo cp -r /tmp/front/* /var/www/estoque-madeireira/
rm -rf /tmp/front
```

### 4.3 Site do Apache

Mande o `.conf` deste repositório para a EC2:

```powershell
scp -i chave.pem deploy\apache\estoque-madeireira.conf ubuntu@SEU_IP:/tmp/
```

Na EC2:

```bash
sudo cp /tmp/estoque-madeireira.conf /etc/apache2/sites-available/
sudo a2ensite estoque-madeireira      # liga o site do projeto
sudo a2dissite 000-default            # desliga a página padrão do Apache
sudo apache2ctl configtest            # deve responder "Syntax OK"
sudo systemctl reload apache2
```

O `FallbackResource /index.html` do `.conf` faz qualquer rota do Angular (`/produtos`, `/vendas`...) abrir o `index.html`. Sem isso, apertar F5 numa tela dá 404.

Para atualizar o front depois, basta repetir 4.1 e 4.2 (o Apache não precisa de reload).

## 5. Comandos úteis (na EC2)

| Para quê | Comando |
|---|---|
| Ver se a API está rodando | `systemctl status estoque-madeireira` |
| Reiniciar a API | `sudo systemctl restart estoque-madeireira` |
| Parar a API | `sudo systemctl stop estoque-madeireira` |
| Log da API ao vivo | `journalctl -u estoque-madeireira -f` |
| Últimas 100 linhas do log | `journalctl -u estoque-madeireira -n 100 --no-pager` |
| Ver os **nomes** das variáveis (sem os valores) | `sudo cut -d= -f1 /etc/estoque-madeireira.env` |
| Status do Apache | `systemctl status apache2` |
| Erros do site | `sudo tail -f /var/log/apache2/estoque-madeireira-error.log` |
| Acessos do site | `sudo tail -f /var/log/apache2/estoque-madeireira-access.log` |
| Status do MySQL | `systemctl status mysql` |
| Memória e swap | `free -h` |

## 6. Teste

Do seu computador:

```powershell
curl.exe http://SEU_IP:8080/health      # {"status":"UP"}
```

Depois abra `http://SEU_IP` no navegador e entre com `admin` / `admin123` (usuário de teste criado pela migration V5).

O Swagger fica em `http://SEU_IP:8080/swagger-ui.html`.

### Se der errado

| Sintoma | Onde olhar |
|---|---|
| `curl` na 8080 não responde | `systemctl status estoque-madeireira` e `journalctl -u estoque-madeireira -n 100`. Confira também a porta 8080 no Security Group |
| Log com `Could not resolve placeholder` | Falta uma variável no `/etc/estoque-madeireira.env` |
| Log com `Access denied for user 'estoque'` | `DB_USERNAME`/`DB_PASSWORD` diferentes do que foi criado no passo 2.3 |
| Front abre, mas o login falha com erro de CORS no navegador | `CORS_ORIGINS` precisa ser exatamente `http://SEU_IP` (sem barra no fim e sem `:80`) |
| Aparece a página padrão do Apache | Faltou `sudo a2dissite 000-default` e o `reload` |
| F5 numa tela do front dá 404 | O site não está usando o `.conf` com `FallbackResource` |
| Upload de imagem falha | Permissão de escrita do usuário `ubuntu` na pasta `UPLOAD_DIR` |
