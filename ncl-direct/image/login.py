# SPDX-License-Identifier: GPL-2.0-or-later
"""Device flow compatible with NCLR ios/main_l1.m. No token cache."""
import http.client
import json
import re
import time
from urllib.parse import urlencode

CLIENT_ID = "da723f82-1e03-48ef-b3ae-313b2e4c34ca"
MS = "login.microsoftonline.com"
API = "api.minecraftservices.com"
AUTH = "/consumers/oauth2/v2.0/"


def request(host, path, data=None, bearer=None):
    headers = {"Accept": "application/json"}
    body = None
    if data is not None:
        if host == MS:
            headers["Content-Type"] = "application/x-www-form-urlencoded"
            body = urlencode(data)
        else:
            headers["Content-Type"] = "application/json"
            body = json.dumps(data)
    if bearer:
        headers["Authorization"] = "Bearer " + bearer
    conn = http.client.HTTPSConnection(host, timeout=30)
    try:
        conn.request("POST" if body else "GET", path, body, headers)
        response = conn.getresponse()
        if host == MS and response.status == 400:
            reason = json.loads(response.read())["error"]
            if reason in ("authorization_pending", "slow_down"):
                return {"error": reason}
        if response.status != 200:
            raise RuntimeError(f"Sign-in failed at {host}{path} (HTTP {response.status})")
        return json.loads(response.read())
    finally:
        conn.close()


def login(notify, ask=request):
    code = ask(MS, AUTH + "devicecode", {"client_id": CLIENT_ID, "scope": "XboxLive.signin"})
    notify("On another device open " + code["verification_uri"] + "\nEnter your code: " + code["user_code"]
           + "\nKeep NCL open. Never share the code.")
    interval = max(5, int(code.get("interval", 5)))
    deadline = time.monotonic() + int(code["expires_in"])
    while time.monotonic() + interval < deadline:
        time.sleep(interval)
        token = ask(MS, AUTH + "token", {"client_id": CLIENT_ID,
                    "grant_type": "urn:ietf:params:oauth:grant-type:device_code",
                    "device_code": code["device_code"]})
        if "access_token" in token:
            break
        if token.get("error") == "slow_down":
            interval += 5
    else:
        raise RuntimeError("Sign-in expired. Try again.")
    notify("Checking Xbox and Minecraft account...")
    xbl = ask("user.auth.xboxlive.com", "/user/authenticate", {
        "Properties": {"AuthMethod": "RPS", "SiteName": "user.auth.xboxlive.com",
                       "RpsTicket": "d=" + token["access_token"]},
        "RelyingParty": "http://auth.xboxlive.com", "TokenType": "JWT"})
    xsts = ask("xsts.auth.xboxlive.com", "/xsts/authorize", {
        "Properties": {"SandboxId": "RETAIL", "UserTokens": [xbl["Token"]]},
        "RelyingParty": "rp://api.minecraftservices.com/", "TokenType": "JWT"})
    uhs = xsts["DisplayClaims"]["xui"][0]["uhs"]
    mc = ask(API, "/authentication/login_with_xbox", {
        "identityToken": "XBL3.0 x=" + uhs + ";" + xsts["Token"]})["access_token"]
    rights = ask(API, "/entitlements/mcstore", bearer=mc)
    if not any(item.get("name") in ("game_minecraft", "product_minecraft")
               for item in rights.get("items", [])):
        raise RuntimeError("Java Edition entitlement not confirmed. Try demo mode.")
    profile = ask(API, "/minecraft/profile", bearer=mc)
    if not re.fullmatch("[0-9a-fA-F]{32}", profile["id"]) or not re.fullmatch(
            "[a-zA-Z0-9_]{1,16}", profile["name"]):
        raise RuntimeError("Invalid Minecraft profile")
    return dict(NCL_MODE="licensed", NCL_TOKEN=mc, NCL_NAME=profile["name"], NCL_ID=profile["id"])
