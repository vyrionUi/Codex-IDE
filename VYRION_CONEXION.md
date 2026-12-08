# Conexión Codex IDE ⇄ backend Vyrion

Permite ver, abrir y editar los **VyrionHubs** del backend desde la app, con actualización en tiempo real.
No hace falta cambiar nada en el backend: usa sus endpoints existentes (`/api/admin/login`, `/api/hubs`,
`/api/hubs/view`, `/api/hubs/save`, `/api/hubs/presence`, `/api/hubs/stream`).

## Cómo usarlo
1. **Ajustes → Vyrion Backend (hubs en tiempo real)**.
2. URL del backend (solo `https://`) y el valor de `VYRION_ADMIN_TOKEN`.
3. **Conectar** → **Abrir hubs en el editor**. Los hubs aparecen como archivos del proyecto «Vyrion Hubs (remoto)».
4. Edita y guarda con el botón de guardar normal.

## Qué hace
- **Tiempo real (SSE):** si otro editor (panel web u otro teléfono) guarda un hub que tienes abierto y no tienes cambios
  pendientes, se actualiza solo. La lista de hubs también se refresca sola.
- **Conflictos:** cada guardado envía la versión sobre la que editaste. Si el servidor ya tiene otra, aparece un diálogo:
  *Cargar servidor* (descarta lo tuyo) o *Sobrescribir* (publica lo tuyo).
- **Presencia:** el panel web y otros clientes ven que estás editando ese hub; en Ajustes ves quién edita ahora.
- **Sin autoguardado remoto por defecto:** los hubs son scripts en producción. Se puede activar en Ajustes
  («Guardar automáticamente en el servidor»). Las pestañas remotas tampoco se guardan solas al salir de la app.
- **Token:** se guarda (si lo pides) cifrado con el Keystore de Android y excluido de las copias de seguridad.
- Crear, renombrar, eliminar y «reemplazar en todo» están bloqueados para hubs remotos (se hacen desde el panel web).

## Rendimiento del arranque (cambios)
- El árbol de archivos se construía **4 veces** al abrir (stats + entrada web + árbol + lista editable): ahora 1.
- Carpetas externas (SAF): `DocumentFile` hacía una consulta por propiedad y archivo; ahora una consulta por carpeta.
- El recuento de archivos de proyectos locales ya no recorre `node_modules`, `.git`, `build`, `dist`…
- La pantalla de inicio se muestra antes de cargar árbol y pestañas.
- El JSON de preferencias (que incluye borradores) se decodifica fuera del hilo principal.
- **Importante:** un APK *debug* (el que genera el workflow por defecto) es mucho más lento en Compose que uno *release*.
  Mide el arranque con el release firmado.

## Sin verificar
Este código se escribió sin poder compilar ni ejecutar la app ni hablar con un backend real. Compila (`./gradlew assembleDebug`)
y prueba primero contra un backend de pruebas.
