import { DEFAULT_RELAY_URL, normalizeRelayUrl } from "./crypto.js";

const api = globalThis.browser ?? globalThis.chrome;
const input = document.getElementById("relay");
const result = document.getElementById("result");

api.storage.local.get("relayUrl").then(({ relayUrl }) => {
  input.value = relayUrl || DEFAULT_RELAY_URL;
});

document.getElementById("save").onclick = async () => {
  const url = normalizeRelayUrl(input.value);
  if (!url) {
    result.textContent = "Geçerli bir https adresi gir.";
    result.className = "error";
    return;
  }
  await api.storage.local.set({ relayUrl: url });
  input.value = url;
  result.textContent = "Kaydedildi.";
  result.className = "ok";
};

document.getElementById("reset").onclick = async () => {
  await api.storage.local.remove("relayUrl");
  input.value = DEFAULT_RELAY_URL;
  result.textContent = "Varsayılan aktarıcıya dönüldü.";
  result.className = "ok";
};
