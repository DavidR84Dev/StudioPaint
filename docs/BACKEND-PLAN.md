# Plan de base de datos y cuentas (futuro, después de la v1.0)

Estado: **solo planificación**. Hoy StudioPaint no tiene servidor: los dibujos y la sesión viven en la tablet (ver [`PRIVACIDAD.md`](PRIVACIDAD.md)). Este documento recoge la decisión tomada en diciembre de 2026 para cuando se quiera publicar la app con cuentas propias y copia en la nube.

## 1. Recomendación

Usar un **backend gestionado**, no un servidor propio. Primera opción: **Supabase** (Postgres + autenticación + almacenamiento de archivos + reglas de acceso por fila).

| Opción | A favor | En contra |
| --- | --- | --- |
| **Supabase** (elegida) | Postgres real; código abierto y autoalojable (encaja con GPL y F-Droid); reglas RLS; región elegible; capa gratuita | Menos "mágico" en Android que Firebase |
| Firebase | Muy fácil en Android | Atado a Google, difícil con F-Droid, costes menos previsibles |
| Appwrite | Código abierto | Menos maduro para este caso |
| Servidor propio | Control total | Seguridad, copias, actualizaciones y cumplimiento legal a cargo del proyecto; sin valor visible para el usuario |

Cambiar de proveedor más adelante es posible porque Supabase es Postgres estándar.

## 2. Qué se guarda y dónde

Los dibujos **no** van en la base de datos (son pesados: capas por teselas).

- **Base de datos (Postgres):** perfil, preferencias, lista de proyectos con metadatos (nombre, fechas, tamaño, versión de formato).
- **Almacenamiento de archivos:** el ZIP de cada proyecto, en una carpeta por usuario protegida por RLS.
- **La app sigue siendo "primero sin conexión":** la nube es copia y sincronización, nunca requisito.
- Se guarda lo mínimo: correo e identificador de usuario.

## 3. Esquema propuesto (borrador)

```sql
create table profiles (
  id uuid primary key references auth.users(id) on delete cascade,
  display_name text not null default '',
  locale text,
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now()
);

create table projects (
  id uuid primary key default gen_random_uuid(),
  owner_id uuid not null references profiles(id) on delete cascade,
  name text not null,
  width int not null check (width > 0),
  height int not null check (height > 0),
  format_version int not null,
  size_bytes bigint not null default 0,
  storage_path text not null,            -- <owner_id>/<project_id>.zip
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now(),
  deleted_at timestamptz
);
create index on projects (owner_id, updated_at desc);

alter table profiles enable row level security;
alter table projects enable row level security;
create policy "own profile" on profiles for all using (id = auth.uid()) with check (id = auth.uid());
create policy "own projects" on projects for all using (owner_id = auth.uid()) with check (owner_id = auth.uid());
-- Storage: bucket "projects", política: el primer segmento de la ruta debe ser auth.uid().
```

Conflictos de sincronización: gana la versión con `updated_at` más reciente; si ambas cambiaron, se conserva una copia ("nombre (conflicto)"). Las fechas son `timestamptz` en UTC.

## 4. Decisiones que condicionan el diseño

1. **Modo Creative (niños): sin cuentas ni datos en la nube.** Evita COPPA (EE. UU.), la protección de menores del RGPD, el consentimiento verificable de los padres y las restricciones de la política "Familias" de Google Play. Si algún día hace falta nube para niños, la gestiona un adulto desde la compuerta existente.
2. **Inicio de sesión:** Google (ya existe) y correo con enlace mágico. No se guardan contraseñas.
3. **Galería pública:** fuera del primer alcance. Exige moderación, denuncias y respuesta ante contenido ilegal.
4. **Cobro:** si hubiera versión de pago, se añaden facturación de Google Play, impuestos y datos de pago; cambia el diseño.

## 5. Seguridad y requisitos de las tiendas

- En el APK solo va la **clave pública (anon)** y la URL. Nunca la clave de servicio ni credenciales de administrador. Todo el acceso lo protegen las reglas RLS.
- Cifrado en tránsito (HTTPS), copias automáticas, borrado real al eliminar la cuenta.
- Google Play exige: política de privacidad, formulario de seguridad de datos y **eliminación de cuenta y datos desde la app**.
- Registrar una región del servidor acorde con la ley de los usuarios objetivo.

## 6. Orden de trabajo

1. Revisar y cerrar este esquema y las reglas de acceso.
2. Crear el proyecto en Supabase (lo crea el propietario del proyecto; las credenciales administrativas no se comparten con nadie).
3. Inicio de sesión (Google y enlace mágico) y migración de la sesión local actual.
4. Subir y bajar proyectos: manual primero, automático después.
5. Eliminar cuenta, actualizar política de privacidad y formulario de Play.
6. Beta cerrada en Google Play (y F-Droid, ver [`FDROID.md`](FDROID.md)).

## 7. Datos que hay que aportar antes de empezar

- País o países objetivo (leyes aplicables y región del servidor).
- URL del proyecto Supabase y clave pública (anon).
- Si habrá cobro.
