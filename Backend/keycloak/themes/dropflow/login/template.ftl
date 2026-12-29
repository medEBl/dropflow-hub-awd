<#-- Mise en page de toutes les pages de connexion : formulaire à gauche, histoire d'une commande à droite.
     Jumelle de Frontend/components/welcome/AuthFrame.tsx. -->
<#macro registrationLayout bodyClass="" displayInfo=false displayMessage=true displayRequiredFields=false>
<#assign home = (client.baseUrl)!"">
<!DOCTYPE html>
<html lang="fr" data-theme="dark">
<head>
    <meta charset="utf-8">
    <meta name="viewport" content="width=device-width, initial-scale=1">
    <meta name="robots" content="noindex, nofollow">
    <title>${msg("loginTitle")}</title>
    <link rel="icon" type="image/svg+xml" href="${url.resourcesPath}/img/icon.svg">
    <#-- Thème clair ou sombre choisi sur le site -->
    <script>if (/(?:^|; )df-theme=light/.test(document.cookie)) document.documentElement.dataset.theme = "light";</script>
    <#list properties.styles?split(' ') as style>
        <link href="${url.resourcesPath}/${style}" rel="stylesheet">
    </#list>
    <script type="importmap">{ "imports": { "rfc4648": "${url.resourcesCommonPath}/vendor/rfc4648/rfc4648.js" } }</script>
    <#if scripts??>
        <#list scripts as script><script src="${script}"></script></#list>
    </#if>
    <script type="module">
        import { startSessionPolling } from "${url.resourcesPath}/js/authChecker.js";
        startSessionPolling("${url.ssoLoginInOtherTabsUrl?no_esc}");
    </script>
    <#if authenticationSession??>
        <script type="module">
            import { checkAuthSession } from "${url.resourcesPath}/js/authChecker.js";
            checkAuthSession("${authenticationSession.authSessionIdHash}");
        </script>
    </#if>
</head>
<body>
<div class="df-auth">
    <div class="df-auth__side">
        <header class="df-wbar">
            <a class="df-logo" href="${home?has_content?then(home, '#')}" aria-label="DropFlow, accueil">
                <span class="df-logo__mark" aria-hidden="true">
                    <svg viewBox="0 0 24 24" fill="none">
                        <path d="M12 2.6c3.1 3.7 4.7 6.2 4.7 8.4a4.7 4.7 0 0 1-9.4 0c0-2.2 1.6-4.7 4.7-8.4Z" fill="#1d0d03"/>
                        <path d="M2.5 18.6c2.4-2.2 4.4-2.2 6.4-.3s4.2 1.9 6.2 0 4-1.9 6.4.3" stroke="#1d0d03" stroke-width="2.3" stroke-linecap="round"/>
                    </svg>
                </span>
                <span class="df-logo__word">Drop<b>Flow</b></span>
            </a>
        </header>
        <main class="df-auth__form">
            <div class="df-auth__head">
                <h1 class="df-h-l"><#nested "header"></h1>
                <#if pageId == "login"><p class="df-p">${msg("dfWelcome")}</p></#if>
            </div>
            <div id="kc-content-wrapper">
                <#if displayMessage && message?has_content && (message.type != 'warning' || !isAppInitiatedAction??)>
                    <div class="alert-${message.type} ${properties.kcAlertClass}" role="alert">${kcSanitize(message.summary)?no_esc}</div>
                </#if>
                <#nested "form">
                <#nested "socialProviders">
                <#if displayInfo><#nested "info"></#if>
            </div>
            <#if pageId == "login" && home?has_content>
                <p class="df-p">${msg("noAccount")} <a class="df-textlink" href="${home}/register">${msg("doRegister")}</a></p>
            </#if>
        </main>
    </div>
    <aside class="df-auth__show" aria-hidden="true">
        <svg class="df-lines" viewBox="0 0 1440 520" preserveAspectRatio="xMidYMid slice">
            <defs>
                <linearGradient id="df-lines" x1="0" x2="1">
                    <stop offset="0" stop-color="#ff9440" stop-opacity="0"/><stop offset=".35" stop-color="#ff7a2f"/>
                    <stop offset=".7" stop-color="#ff5470"/><stop offset="1" stop-color="#ff5470" stop-opacity="0"/>
                </linearGradient>
            </defs>
            <#list ["M-40 210 C 220 90, 420 330, 700 200 S 1180 80, 1480 220", "M-40 290 C 260 190, 460 400, 760 280 S 1200 190, 1480 310", "M-40 370 C 240 300, 520 460, 800 360 S 1160 290, 1480 400"] as d>
                <g style="--i: ${d?index}">
                    <path d="${d}" pathLength="1" stroke="url(#df-lines)"/>
                    <circle r="5" style='offset-path: path("${d}")'/>
                </g>
            </#list>
        </svg>
        <div class="df-story">
            <div class="df-story__head"><span>${msg("dfStory")}</span><b>#1042</b></div>
            <ol class="df-story__list">
                <#list [
                    '<path d="M6 2 3 6v14a2 2 0 0 0 2 2h14a2 2 0 0 0 2-2V6l-3-4Z"/><path d="M3 6h18"/><path d="M16 10a4 4 0 0 1-8 0"/>',
                    '<path d="M22 16.92v3a2 2 0 0 1-2.18 2 19.79 19.79 0 0 1-8.63-3.07 19.5 19.5 0 0 1-6-6 19.79 19.79 0 0 1-3.07-8.67A2 2 0 0 1 4.11 2h3a2 2 0 0 1 2 1.72 12.84 12.84 0 0 0 .7 2.81 2 2 0 0 1-.45 2.11L8.09 9.91a16 16 0 0 0 6 6l1.27-1.27a2 2 0 0 1 2.11-.45 12.84 12.84 0 0 0 2.81.7A2 2 0 0 1 22 16.92z"/>',
                    '<path d="M14 18V6a2 2 0 0 0-2-2H4a2 2 0 0 0-2 2v11a1 1 0 0 0 1 1h2"/><path d="M15 18H9"/><path d="M19 18h2a1 1 0 0 0 1-1v-3.65a1 1 0 0 0-.22-.624l-3.48-4.35A1 1 0 0 0 17.52 8H14"/><circle cx="17" cy="18" r="2"/><circle cx="7" cy="18" r="2"/>',
                    '<path d="M19 7V4a1 1 0 0 0-1-1H5a2 2 0 0 0 0 4h15a1 1 0 0 1 1 1v4h-3a2 2 0 0 0 0 4h3a1 1 0 0 0 1-1v-2a1 1 0 0 0-1-1"/><path d="M3 5v14a2 2 0 0 0 2 2h15a1 1 0 0 0 1-1v-4"/>'
                ] as icon>
                    <li><button type="button" tabindex="-1">
                        <span class="df-story__node"><svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round">${icon?no_esc}</svg></span>
                        <span><b>${msg("dfStage" + icon?counter)}</b><span class="df-small">${msg("dfStage" + icon?counter + "Text")}</span></span>
                    </button></li>
                </#list>
            </ol>
        </div>
    </aside>
</div>
<script>
    // Même histoire animée que sur le site : une étape à la fois, en boucle
    (() => {
        const list = document.querySelector(".df-story__list");
        const steps = [...list.children];
        const still = matchMedia("(prefers-reduced-motion: reduce)").matches;
        let stage = still ? steps.length - 1 : 0;
        const show = () => {
            list.style.setProperty("--p", stage / (steps.length - 1));
            steps.forEach((li, i) => (li.className = i < stage ? "is--done" : i === stage ? "is--now" : ""));
        };
        show();
        if (!still) setInterval(() => { stage = (stage + 1) % steps.length; show(); }, 2600);
    })();
</script>
</body>
</html>
</#macro>
