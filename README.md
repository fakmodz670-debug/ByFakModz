# ByFak Bot v2.0 — projeto Android

## Login demonstrativo
- Login: `FakModz`
- Senha: `123`

Credenciais fixas de demonstração, não são autenticação forte. Troque-as antes de qualquer distribuição e não reutilize senhas pessoais.

## Recursos implementados
- Tela de login com bloqueio para credenciais incorretas.
- Interface escura, bolhas de chat e avatares.
- Notas: adicionar (modo guiado ou sintaxe), listar, editar, excluir, pesquisar.
- Fixar/desafixar notas e favoritos.
- Pastas: escolher pasta, listar pastas e mover notas.
- Lembretes armazenados localmente e listagem/exclusão. **Não há notificação automática nesta versão.**
- Histórico de comandos/mensagens e limpeza do histórico.
- Fontes do chat: sans, serif, mono e cursive.
- Cofre local com criptografia AES-GCM e chave mantida pelo Android Keystore.
- Backup/restauração em JSON de notas, lembretes e histórico. Por segurança, o cofre não é exportado.

## Comandos
Digite `.ajuda` dentro do app para ver a lista completa.
Exemplos:
- `.addnota Título | Texto`
- `.editar 1 Novo título | Novo texto`
- `.fixar 1`
- `.favoritar 1`
- `.pasta Estudos`
- `.mover 1 Estudos`
- `.lembrete Estudar | amanhã 18:00`
- `.addemail` ou `.addsenha` para cadastrar uma entrada no cofre
- `.cofre`
- `.backup`
- `.restaurar COLE_O_JSON`

## Compilação
Projeto Android nativo Kotlin + Jetpack Compose. Requer JDK 17, Android SDK API 35 e Gradle 8.9. Abra a pasta raiz em IDE compatível e execute `assembleDebug`. O Android Code Studio pode não suportar todos os recursos de Gradle/Compose.

O APK debug, quando compilado com sucesso, fica em `app/build/outputs/apk/debug/app-debug.apk`.


## Gerar o APK pelo GitHub usando somente o celular

1. Extraia este ZIP no celular. Não envie o ZIP fechado para o repositório.
2. Entre em https://github.com e crie uma conta ou entre na sua.
3. Toque em **+** e escolha **New repository**. Dê um nome, por exemplo `ByFakBot`, escolha Public ou Private e crie o repositório.
4. Dentro do repositório, use **Add file → Upload files**.
5. Selecione os arquivos e pastas que estão DENTRO da pasta `ByFakBot-GitHub-Export` extraída. Envie também a pasta oculta `.github`, que contém a configuração de compilação. Se o seletor esconder `.github`, ative a opção de mostrar arquivos ocultos ou use o navegador em modo para computador.
6. Confirme em **Commit changes**. O envio para a branch `main` inicia a compilação automaticamente.
7. Abra **Actions**, entre na execução mais recente e aguarde o resultado.
8. Quando ficar verde (**Success**), abra a execução e procure **Artifacts**. Toque em **ByFak-Bot-APK** para baixar. Extraia o arquivo e instale `app-debug.apk`.

Se falhar, abra a execução em **Actions**, copie o erro vermelho e envie aqui.

**Importante:** o workflow usa Gradle 8.9 e Java 17 na nuvem; não depende do Gradle 7.4.2 do Android Code Studio. O ZIP contém o projeto-fonte e a automação, não um APK já compilado.
