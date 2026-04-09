# WALHALLA MMO - PLAN DE EJECUCION DUNGEONS 4 TIPOS
Fecha: 2026-04-05
Estado: ACTIVO
Rama de trabajo: `feature/dungeons-4types-contract-phase1`

## Objetivo
Llevar WalhallaDungeons al contrato jugable de 4 tipos, con prioridad en estabilidad de servidor y claridad para el jugador.

## Fase 1 - Reactivar runtime 4 tipos (EN CURSO)
- Restaurar runtime de `WORLD_RIFT`, `KEY_INSTANCE`, `CITY_TOWER`, `ADMIN_CAVE`.
- Restaurar comandos admin/jugables de dungeons requeridos por operación.
- Restaurar ciclo de portales (spawn, interacción, expiración, cierre por salida).
- Gate de aceptación:
  - Build pasa.
  - Flujo start/clear/fail/exit funciona por modo.

## Fase 2 - Reglas de capacidad canon (INMEDIATA)
- Aplicar regla obligatoria para tipo 1 y tipo 2:
  - safe/discutida: `1-2` jugadores
  - épica: `1-4` jugadores
- Enforzar en runtime para evitar drift de config.
- Gate de aceptación:
  - Si config se desalinea, runtime corrige y registra warning.

## Fase 3 - Tipo 4 Albion (base técnica)
- Definir soporte de mapa predefinido para `ADMIN_CAVE`.
- Añadir estructura para 8 mapas (biomas distintos) y selección por preset.
- Hacer instancia jugable por secciones (progreso por limpieza, no temporizador).
- Proteger entorno como espacio no destructible para jugador dentro de la instancia.
- Gate de aceptación:
  - El flujo de secciones y jefe final funciona sin eventos por tiempo.

## Fase 4 - Jefes MMO por fases (tipo 4)
- Implementar fases de jefe con escalado y feedback visual claro.
- Garantizar silueta/escala de jefe reconocible para jugador.
- Integrar arena final delimitada para boss.
- Gate de aceptación:
  - El jefe no se siente como mob normal.
  - Cada fase altera dificultad/comportamiento.

## Fase 5 - Contenido y operación
- Publicar configuración inicial de 8 mapas admin cave por bioma.
- Documentar comandos y checklist QA para admin.
- Validar loop completo en test server.
- Gate de aceptación:
  - QA funcional pasa para los 4 tipos.
  - Entrega de jars lista para subida manual.

## Riesgos abiertos
- Carga técnica de mantener compatibilidad con módulos externos en runtime real.
- Riesgo de regressión por refactor grande si se mezcla con cambios de gameplay no críticos.
- Necesidad de iteración visual para lograr identidad Albion en tipo 4.

## Estrategia de entrega
- PRs chicos por fase cuando sea posible.
- Primero funcionalidad estable, luego pulido visual y balance fino.
