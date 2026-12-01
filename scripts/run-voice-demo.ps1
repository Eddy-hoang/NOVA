<#
.SYNOPSIS
    Runs a quick Phase A Push-to-Talk voice turn demo against running Java (8080) & AI Engine (8000).
#>
[CmdletBinding()]
param(
    [string]$Utterance = "Bật đèn học giúp tôi",
    [string]$ApiBase = "http://127.0.0.1:8080/api/v1"
)

$ErrorActionPreference = "Stop"
$root = Split-Path -Parent $PSScriptRoot
$pyExe = Join-Path $root "apps\ai-engine\.venv\Scripts\python.exe"
if (-not (Test-Path $pyExe)) {
    Write-Error "Missing $pyExe. Run scripts/ai-engine-setup.ps1 first."
    exit 1
}

$script = @"
import base64, io, math, secrets, struct, wave
import httpx

buf = io.BytesIO()
with wave.open(buf, 'wb') as w:
    w.setnchannels(1)
    w.setsampwidth(2)
    w.setframerate(16000)
    frames = b''.join(struct.pack('<h', int(6000 * math.sin(2 * math.pi * 440 * i / 16000))) for i in range(4800))
    w.writeframes(frames)
audio_b64 = base64.b64encode(buf.getvalue()).decode('ascii')

email = f'demo-{secrets.token_hex(4)}@nova.local'
pw = 'DemoPass123!'
with httpx.Client(base_url='$ApiBase', timeout=15.0) as c:
    r = c.post('/auth/register', json={'email': email, 'password': pw, 'displayName': 'Voice Demo'})
    r.raise_for_status()
    headers = {'Authorization': 'Bearer ' + r.json()['accessToken']}
    c.post('/devices', headers=headers, json={'deviceCode': f'lamp-{secrets.token_hex(2)}', 'name': 'Đèn học thông minh', 'deviceType': 'LIGHT'}).raise_for_status()
    conv = c.post('/conversations', headers=headers, json={'title': 'Phase A Voice Demo'})
    conv.raise_for_status()
    cid = conv.json()['id']
    vt = c.post(f'/conversations/{cid}/voice-turn', headers=headers, json={
        'audioBase64': audio_b64,
        'format': 'WAV',
        'sampleRateHz': 16000,
        'channels': 1,
        'languageHint': 'vi',
        'mockTranscriptHint': '''$Utterance'''
    })
    vt.raise_for_status()
    data = vt.json()
    print('Transcript     :', data['transcript'])
    print('Assistant Reply:', data['assistantReply'])
    print('Executed Tools :', data['executedTools'])
    print('TTS Audio      :', data['audioFormat'], data['sampleRateHz'], 'Hz,', data['durationMs'], 'ms, simulated=', data['simulated'])
"@

& $pyExe -c $script
exit $LASTEXITCODE
