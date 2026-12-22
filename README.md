# Folio

Leitor de PDF para Android no estilo Kindle.

- Encontra sozinho todos os PDFs do celular e mostra como uma biblioteca.
- Se um livro não aparecer sozinho, toque em **+** e escolha o arquivo: ele abre e fica salvo na biblioteca junto com os outros.
- Coleções: crie coleções (por gênero, por tipo, como quiser) e marque em quais cada livro entra. Toque numa coleção para ver só os livros dela.
- Busca: digite parte do título ou do nome do autor. Maiúsculas e acentos não importam.
- Cada livro mostra o autor (quando o PDF informa), quanto já foi lido e um selo "New" se ainda não foi aberto.
- Abre cada livro na página em que você parou.
- Marcadores: toque na fita para marcar uma página; a lista de marcadores leva você de volta.
- Modo escuro: a página fica quase preta com letras claras. No modo claro, a página ganha um tom de papel.
- Uma página por vez: deslize para o lado ou toque nas bordas para virar. Toque no meio para abrir o menu. Pinça ou dois toques para dar zoom.

## Instalar no celular

1. No celular, abra a página **Releases** deste repositório e baixe `Folio.apk`.
2. Abra o arquivo baixado. O Android pede uma vez para permitir a instalação a partir dessa fonte: permita.
3. Abra o Folio e toque em **Allow access**. Na tela do Android, ligue a chave de acesso a todos os arquivos e volte para o app.

## Atualizar

Baixe o `Folio.apk` mais novo e abra. Ele instala por cima do antigo e mantém seu progresso e seus marcadores.

## Como é construído

Cada envio para a branch `main` roda `.github/workflows/build.yml` no GitHub:

- **Build APK** roda os testes unitários, compila e publica `Folio.apk` na release `latest`.
- **Run the app on an emulator** abre o app num emulador Android, lê um livro de teste, marca uma página, liga e desliga o modo escuro, fecha o app e confere que ele reabre na mesma página.

A chave de assinatura não fica no código: está nos segredos do repositório no GitHub (`SIGNING_KEYSTORE_B64` e `SIGNING_PASSWORD`), para que todas as versões tenham a mesma assinatura. Quem copiar este repositório precisa criar a própria chave e os próprios segredos.

## Limites

- Páginas de PDF são fixas: não há mudança de tamanho de fonte como no Kindle; use o zoom.
- O modo escuro inverte a página inteira, então fotos dentro do PDF aparecem em negativo.
- PDFs com senha não são abertos.
