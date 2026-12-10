<#
.SYNOPSIS
  Récupère un jeton d'accès Keycloak à coller dans le bouton « Authorize » de Swagger UI (http://localhost:8081/swagger-ui.html).

.DESCRIPTION
  Utilise le client public « dropwear-frontend » (flux « password », réservé au développement local).
  Les utilisateurs de développement (fournisseur1, marchand1, admin1…) et leurs mots de passe sont définis dans
  Backend/infrastructure/keycloak/dropwear-realm.json. Le mot de passe n'est jamais écrit dans ce script.
  Le jeton expire après quelques minutes : relancer le script pour en obtenir un nouveau.

.EXAMPLE
  .\get-token.ps1 -Username marchand1 -Password '<mot de passe du realm>' | Set-Clipboard
#>
param(
    [Parameter(Mandatory = $true)] [string] $Username,
    [Parameter(Mandatory = $true)] [string] $Password,
    [string] $KeycloakUrl = 'http://localhost:8180',
    [string] $Realm = 'dropwear',
    [string] $ClientId = 'dropwear-frontend'
)

$ErrorActionPreference = 'Stop'
$body = @{ grant_type = 'password'; client_id = $ClientId; username = $Username; password = $Password }
try {
    $response = Invoke-RestMethod -Method Post -Uri "$KeycloakUrl/realms/$Realm/protocol/openid-connect/token" -Body $body
} catch {
    Write-Error "Jeton refusé par $KeycloakUrl (utilisateur ou mot de passe incorrect, ou realm non importé) : $($_.Exception.Message)"
    exit 1
}
$response.access_token
