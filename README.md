# Cápsula

Este repositório tem **dois apps**:
- **Cápsula** (`app/`): a cápsula animada em volta da câmera.
- **Always On** (`alwayson/`): tela de relógio, bateria e música ao apagar a tela carregando (estilo StandBy). Funciona sozinho, sem o Cápsula.


App Android (Kotlin + Jetpack Compose) que coloca uma cápsula animada em volta da câmera frontal, no estilo Material 3 Expressive.

## Funcionalidades
- Cápsula sobre a câmera, com botão para **encaixar automaticamente** no furo da câmera
- Ajuste de posição, largura, altura e cor (Preto, Material You, Grafite)
- **Gestos configuráveis**: toque, toque duplo e toque longo, com 15 ações (painel, play/pause, faixa, lanterna, captura de tela, notificações, configurações rápidas, bloquear, início, voltar, recentes, códigos, abrir app)
- **Música tocando**: capa do álbum + barras animadas; painel com título, barra de progresso arrastável e controles
- **Pop-up de notificações** com ícone do app; tocar abre a notificação
- **Aviso de carregamento** com porcentagem da bateria
- **Painel de controles**: lanterna, captura, notificações, bloquear, brilho e volume
- **Atalhos de apps** no painel
- **Códigos QR e de barras** salvos (Pix, Wi-Fi, carteirinha…)
- Oculta na horizontal (opcional), vibração no toque longo

## Como gerar o APK
Cada envio para o GitHub dispara o workflow `.github/workflows/build.yml`, que compila e publica o APK em **Releases**.

Localmente: abra a pasta no Android Studio e use *Build → Build APK(s)*.

## Primeiro uso
1. Instale o APK (permita "instalar apps desconhecidos" para o navegador/arquivos).
2. Abra o Cápsula e ative **Acessibilidade** e **Acesso a notificações**.
3. Se o Android mostrar "Configuração restrita": Informações do app → menu ⋮ → **Permitir configurações restritas**, e ative de novo.
4. Toque em **Encaixar na câmera automaticamente**.
