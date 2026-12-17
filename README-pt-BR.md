# Rastreador de erros

[![GitHub license](https://img.shields.io/github/license/KitsunePie/AppErrorTracker?color=blue&style=flat-square)](https://github.com/KitsunePie/AppErrorTracker/blob/master/LICENSE)
[![GitHub CI](https://img.shields.io/github/actions/workflow/status/KitsunePie/AppErrorTracker/commit_ci.yml?label=CI%20builds&style=flat-square)](https://github.com/KitsunePie/AppErrorTracker/actions/workflows/commit_ci.yml)
[![GitHub release](https://img.shields.io/github/v/release/KitsunePie/AppErrorTracker?display_name=release&logo=github&color=green&style=flat-square)](https://github.com/KitsunePie/AppErrorTracker/releases)
![GitHub all releases](https://img.shields.io/github/downloads/KitsunePie/AppErrorTracker/total?label=downloads&style=flat-square)
![GitHub all releases](https://img.shields.io/github/downloads/Xposed-Modules-Repo/com.fankes.apperrorstracking/total?label=LSPosed%20downloads&labelColor=F48FB1&style=flat-square)

[![Telegram CI](https://img.shields.io/badge/CI%20builds-Telegram-blue.svg?logo=telegram&style=flat-square)](https://t.me/AppErrorTracker_CI)
[![Telegram Official Channel](https://img.shields.io/badge/official%20channel-Telegram-blue.svg?logo=telegram&style=flat-square)](https://t.me/AppErrorTracker)
[![Telegram Channel](https://img.shields.io/badge/channel-Telegram-blue.svg?logo=telegram&style=flat-square)](https://t.me/XiaofangDaily)
[![Telegram](https://img.shields.io/badge/discussion-Telegram-blue.svg?logo=telegram&style=flat-square)](https://t.me/XiaofangInternet)
[![QQ](https://img.shields.io/badge/discussion-QQ-blue.svg?logo=tencent-qq&logoColor=red&style=flat-square)](https://qm.qq.com/cgi-bin/qm/qr?k=dp2h5YhWiga9WWb_Oh7kSHmx01X8I8ii&jump_from=webapi&authKey=Za5CaFP0lk7+Zgsk2KpoBD7sSaYbeXbsDgFjiWelOeH4VSionpxFJ7V0qQBSqvFM)
[![QQ Channel](https://img.shields.io/badge/discussion-QQ%20频道-blue.svg?logo=tencent-qq&logoColor=red&style=flat-square)](https://pd.qq.com/s/44gcy28h)

<img src="img-src/icon.png" width = "100" height = "100" alt="LOGO"/>

[English](README.md) |
Português (Brasil) |
[简体中文](README-zh-CN.md) |
[繁體中文 (香港)](README-zh-HK.md) |
[繁體中文 (澳門)](README-zh-MO.md) |
[繁體中文 (台灣)](README-zh-TW.md) |
[日本語](README-ja-JP.md)

Acompanhe os erros dos apps no Android.

## Sobre o módulo

Este projeto é um módulo Xposed para Android, feito para desenvolvedores de apps Android.

Quando não for possível conectar o dispositivo a um computador e depurar pelo ADB, use o módulo para capturar rapidamente exceções dos apps instalados
e identificar o problema.

Os registros de falhas são valiosos para quem desenvolve apps. Mesmo sem ser desenvolvedor, você pode usar este módulo para compartilhar informações
sobre os erros e ajudar a resolvê-los mais rápido.

Ao ser ativado, o Rastreador de erros se integra aos serviços do sistema. Por padrão, ele captura erros dos apps pelo mecanismo de tratamento de
falhas
do próprio sistema e exibe avisos de acordo com o modelo de configuração de apps selecionado.

## Compatibilidade

- Recomendamos o **LSPosed** (escopo “Framework do Sistema”)
- Compatível com Android 7.0 ou superior

### Casos especiais

Se o app captura uma exceção por conta própria, usando `Thread.UncaughtExceptionHandler` ou ferramentas como o **Bugly**, e não a repassa ao sistema,
o módulo não a captura por padrão.

A partir do Android 8.0, ative “Registrar erros não reportados” (desativado por padrão) para complementar o histórico com os registros de falhas do
sistema.

- Esses registros ficam apenas no histórico de erros e não geram avisos. O próprio app continua responsável por exibir a tela de erro
- Se o mesmo erro chegar posteriormente ao mecanismo de tratamento de falhas do sistema, os registros serão combinados automaticamente e os avisos
  voltarão a seguir o modelo de configuração

O recurso depende do mecanismo de registro do sistema e pode não funcionar em todos os sistemas. Exceções capturadas por blocos `try-catch` comuns no
código do app também ficam fora do registro.

## Recursos

- [x] Substitui as caixas de diálogo de falha dos apps exibidas pelo sistema
- [x] Oferece avisos por caixa de diálogo, notificação ou toast
- [x] Exibe erros de diferentes processos do app
- [x] Registra o histórico de erros, acessível pelo bloco “Histórico de erros” nas configurações rápidas ou pela tela principal
- [x] Agrupa erros semelhantes por problema
- [x] Permite configurar o tipo de aviso de cada app com modelos de configuração
- [x] Permite copiar, compartilhar e exportar relatórios de erro

## Canais de distribuição

| <img src="https://avatars.githubusercontent.com/in/15368?s=64&v=4" width = "30" height = "30" alt="LOGO"/> | [GitHub CI](https://github.com/KitsunePie/AppErrorTracker/actions/workflows/commit_ci.yml) | Builds automáticas de CI (beta) |
|------------------------------------------------------------------------------------------------------------|--------------------------------------------------------------------------------------------|---------------------------------|

| <img src="https://github.com/peter-iakovlev/Telegram/blob/public/Icon.png?raw=true" width = "30" height = "30" alt="LOGO"/> | [Canal de CI no Telegram](https://t.me/AppErrorTracker_CI) | Builds automáticas de CI (beta) |
|-----------------------------------------------------------------------------------------------------------------------------|------------------------------------------------------------|---------------------------------|

| <img src="https://avatars.githubusercontent.com/in/15368?s=64&v=4" width = "30" height = "30" alt="LOGO"/> | [GitHub Releases](https://github.com/KitsunePie/AppErrorTracker/releases) | Versões oficiais (estáveis) |
|------------------------------------------------------------------------------------------------------------|---------------------------------------------------------------------------|-----------------------------|

| <img src="https://avatars.githubusercontent.com/u/78217009?s=200&v=4?raw=true" width = "30" height = "30" alt="LOGO"/> | [Xposed-Modules-Repo](https://github.com/Xposed-Modules-Repo/com.fankes.apperrorstracking/releases) | Versões oficiais (estáveis) |
|------------------------------------------------------------------------------------------------------------------------|-----------------------------------------------------------------------------------------------------|-----------------------------|

O módulo é distribuído apenas pelos canais indicados acima. Não nos responsabilizamos por versões baixadas de fontes não oficiais nem pelos efeitos
que elas possam causar.

### Qual versão do módulo escolher

O projeto oferece dois tipos de pacote de instalação, **modern** e **legacy**.

- As versões **modern** são destinadas a frameworks Xposed compatíveis com a API libxposed, como o LSPosed
- As versões **legacy** são destinadas a frameworks Xposed compatíveis com a Xposed Framework API, como versões antigas do LSPosed (≤ 1.9.0) e o
  EdXposed

A versão **modern** oferece recarregamento a quente automático no LSPosed 2.1.0 ou superior. Após a primeira instalação, as atualizações do módulo
entram em vigor sem precisar reiniciar o sistema.

## Como contribuir com traduções

Contribuições são bem-vindas. Ajude a traduzir o projeto para o idioma do seu país ou região.

Consulte a [Translation Contributors](TRANSLATORS.md).

## Observações

1. Este software é gratuito, desenvolvido por interesse pessoal e destinado ao aprendizado e à troca de conhecimentos. Se você pagou por ele em um
   canal não oficial, pode ter sido vítima de fraude. Se notar alguma atividade suspeita, avise nossa equipe.
2. Este software é licenciado sob a **GNU Affero General Public License (AGPL 3.0)**. A licença estabelece os seguintes requisitos.
    1. Toda obra derivada deve usar a mesma licença AGPLv3
    2. Ao distribuir este software ou versões modificadas, é preciso fornecer o código-fonte completo
    3. O aviso de direitos autorais original e as informações da licença devem ser mantidos
    4. Não podem ser impostas restrições adicionais que limitem o uso livre do software por outras pessoas
3. Incentivamos a distribuição livre e o aprimoramento do software sob os termos da AGPLv3. Respeite os créditos e não se passe pelo autor original.

## Mais projetos

<!--suppress HtmlDeprecatedAttribute -->
<div align="center">
    <h2>Ei, espere aí! 👋</h2>
    <h3>Se este projeto foi útil para você, que tal conhecer os meus outros projetos?</h3>
    <h3>Se gostar, fique à vontade para me seguir ou deixar uma estrela ⭐️!</h3>
    <h1><a href="https://github.com/fankes/fankes/blob/main/project-promote/README.md">→ Veja mais dos meus projetos ←</a></h1>
</div>

## Star History

[![Star History Chart](https://api.star-history.com/chart?repos=KitsunePie/AppErrorTracker&type=date&legend=top-left&sealed_token=A1gr7fqoVkb_cfNVAqsP2-cUkQQasPJzx02KPDXmBQl1Kf6xFlVSa-6eBAT3-O86mJu6AbujmsQIxFrfXJGDno59vwhHTzCx7mFvKSWswYZkFRhiSDUACg)](https://www.star-history.com/?repos=KitsunePie%2FAppErrorTracker&type=date&legend=top-left)

## Licença

- [AGPL-3.0](https://www.gnu.org/licenses/agpl-3.0.html)

```
Copyright (C) 2017 Fankes Studio(qzmmcn@163.com)

This program is free software: you can redistribute it and/or modify
it under the terms of the GNU Affero General Public License as
published by the Free Software Foundation, either version 3 of the
License, or (at your option) any later version.

This program is distributed in the hope that it will be useful,
but WITHOUT ANY WARRANTY; without even the implied warranty of
MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
GNU Affero General Public License for more details.

You should have received a copy of the GNU Affero General Public License
along with this program.  If not, see <https://www.gnu.org/licenses/>.
```

Powered by [YukiHook](https://github.com/HighCapable/YukiHook)

Direitos autorais © 2017 Fankes Studio(qzmmcn@163.com)