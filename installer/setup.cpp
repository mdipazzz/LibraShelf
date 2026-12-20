// LibraShelf Setup: instalador, actualizador y desinstalador en uno (Win32, sin dependencias).
//
// Uso:
//   LibraShelf-Setup.exe                      instala (o actualiza si ya hay una instalación)
//   LibraShelf-Setup.exe --update --wait-pid N  actualiza esperando a que termine el proceso N (lo lanza la propia app)
//   LibraShelf-Setup.exe --auto               empieza sin esperar a que se pulse el botón
//   Uninstall.exe --uninstall                 desinstala (es una copia de este mismo programa sin el paquete)
//
// El paquete (un .zip con la carpeta de la app) va pegado al final del .exe:
//   [exe][zip][uint64 tamaño del zip]["LSHLFPK1"]
// Se compila con build.ps1 / build.sh (ver README en esta carpeta).

#ifndef UNICODE
#define UNICODE
#endif
#ifndef _UNICODE
#define _UNICODE
#endif
#define WINVER 0x0A00
#define _WIN32_WINNT 0x0A00
#include <windows.h>
#include <windowsx.h>
#include <shlobj.h>
#include <shobjidl.h>
#include <shellapi.h>
#include <dwmapi.h>
#include <string>
#include <vector>
#include <filesystem>
#include <cstdint>
#include <cstring>

#if __has_include("version.h")
#include "version.h"   // lo genera la compilación en GitHub con la versión real
#endif
#ifndef APP_VERSION
#define APP_VERSION L"1.0.0"
#endif
#define APP_NAME L"LibraShelf"
#define APP_EXE L"LibraShelf.exe"
#define APP_PUBLISHER L"mdipazzz"
// Carpeta donde LibraShelf guarda sus datos (ajustes, biblioteca, copias). Se borra solo si el usuario lo marca al desinstalar.
#ifndef DATA_DIR
#define DATA_DIR L"%APPDATA%\\LibraShelf"
#endif
static const wchar_t* UNINSTALL_KEY = L"Software\\Microsoft\\Windows\\CurrentVersion\\Uninstall\\LibraShelf";
static const char MAGIC[8] = {'L','S','H','L','F','P','K','1'};

namespace fs = std::filesystem;

// ---------------------------------------------------------------- textos
static bool g_es = false;
static const wchar_t* T(const wchar_t* es, const wchar_t* en) { return g_es ? es : en; }

// ---------------------------------------------------------------- estado
enum Mode { M_INSTALL, M_UPDATE, M_UNINSTALL };
static Mode g_mode = M_INSTALL;
static bool g_auto = false;
static DWORD g_waitPid = 0;
static HWND g_wnd = nullptr, g_edit = nullptr;
static HFONT g_fTitle, g_fText, g_fSmall;
static HBRUSH g_brEdit;
static float g_scale = 1.0f;
static std::wstring g_dir;          // carpeta de instalación
static std::wstring g_status;
static float g_progress = 0.0f;
static bool g_busy = false, g_done = false, g_failed = false;
static bool g_hadDesktopLnk = false;

static int S(int v) { return (int)(v * g_scale + 0.5f); }

// colores
static const COLORREF C_BG = RGB(32, 32, 32), C_BAR = RGB(24, 24, 24), C_TEXT = RGB(255, 255, 255), C_MUTED = RGB(150, 150, 150),
    C_BOX = RGB(43, 43, 43), C_LINE = RGB(70, 70, 70), C_ACC = RGB(208, 188, 255), C_ACC_H = RGB(224, 208, 255), C_ACC_TXT = RGB(29, 27, 32),
    C_BTN2 = RGB(52, 52, 52), C_BTN2_H = RGB(66, 66, 66), C_DIS = RGB(95, 95, 95);

enum { ID_BROWSE = 1, ID_DESK, ID_LAUNCH, ID_PRIMARY, ID_CANCEL, ID_DATA };
enum Kind { K_PRIMARY, K_SECOND, K_CHECK };
struct Ctl { int id; Kind kind; RECT r; std::wstring text; bool checked = false, enabled = true, visible = true; };
static std::vector<Ctl> g_ctl;
static int g_hover = 0, g_press = 0;
static RECT g_editBox;

static Ctl* C(int id) { for (auto& c : g_ctl) if (c.id == id) return &c; return nullptr; }

// ---------------------------------------------------------------- utilidades
static std::wstring expand(const std::wstring& s) {
    wchar_t buf[MAX_PATH * 2]; DWORD n = ExpandEnvironmentStringsW(s.c_str(), buf, MAX_PATH * 2);
    return n ? std::wstring(buf) : s;
}
static std::wstring knownFolder(const KNOWNFOLDERID& id) {
    PWSTR p = nullptr; std::wstring out;
    if (SUCCEEDED(SHGetKnownFolderPath(id, 0, nullptr, &p))) out = p;
    CoTaskMemFree(p); return out;
}
static std::wstring startMenuLnk() { return knownFolder(FOLDERID_Programs) + L"\\" APP_NAME L".lnk"; }
static std::wstring desktopLnk() { return knownFolder(FOLDERID_Desktop) + L"\\" APP_NAME L".lnk"; }

static std::wstring regGet(const wchar_t* name) {
    wchar_t buf[2048]; DWORD sz = sizeof(buf);
    if (RegGetValueW(HKEY_CURRENT_USER, UNINSTALL_KEY, name, RRF_RT_REG_SZ, nullptr, buf, &sz) == ERROR_SUCCESS) return buf;
    return L"";
}
static void regSet(const wchar_t* name, const std::wstring& v) {
    RegSetKeyValueW(HKEY_CURRENT_USER, UNINSTALL_KEY, name, REG_SZ, v.c_str(), (DWORD)((v.size() + 1) * sizeof(wchar_t)));
}
static void regSetDword(const wchar_t* name, DWORD v) { RegSetKeyValueW(HKEY_CURRENT_USER, UNINSTALL_KEY, name, REG_DWORD, &v, sizeof(v)); }

static void post(const std::wstring& status, float progress) {
    g_status = status; g_progress = progress;
    if (g_wnd) InvalidateRect(g_wnd, nullptr, FALSE);
}

static bool makeLink(const std::wstring& lnk, const std::wstring& target, const std::wstring& workdir) {
    IShellLinkW* l = nullptr;
    if (FAILED(CoCreateInstance(CLSID_ShellLink, nullptr, CLSCTX_INPROC_SERVER, IID_IShellLinkW, (void**)&l))) return false;
    l->SetPath(target.c_str()); l->SetWorkingDirectory(workdir.c_str()); l->SetIconLocation(target.c_str(), 0);
    l->SetDescription(APP_NAME);
    IPersistFile* pf = nullptr; bool ok = false;
    if (SUCCEEDED(l->QueryInterface(IID_IPersistFile, (void**)&pf))) { ok = SUCCEEDED(pf->Save(lnk.c_str(), TRUE)); pf->Release(); }
    l->Release(); return ok;
}

// Ejecuta una línea de comandos oculta y entrega cada línea de salida (stdout+stderr). Devuelve el código de salida o -1.
template <class F> static int runCapture(const std::wstring& cmdline, F onLine) {
    SECURITY_ATTRIBUTES sa{sizeof(sa), nullptr, TRUE};
    HANDLE rd = nullptr, wr = nullptr;
    if (!CreatePipe(&rd, &wr, &sa, 0)) return -1;
    SetHandleInformation(rd, HANDLE_FLAG_INHERIT, 0);
    STARTUPINFOW si{}; si.cb = sizeof(si); si.dwFlags = STARTF_USESTDHANDLES | STARTF_USESHOWWINDOW; si.wShowWindow = SW_HIDE;
    si.hStdOutput = wr; si.hStdError = wr; si.hStdInput = GetStdHandle(STD_INPUT_HANDLE);
    PROCESS_INFORMATION pi{}; std::wstring cl = cmdline;
    if (!CreateProcessW(nullptr, cl.data(), nullptr, nullptr, TRUE, CREATE_NO_WINDOW, nullptr, nullptr, &si, &pi)) { CloseHandle(rd); CloseHandle(wr); return -1; }
    CloseHandle(wr);
    char buf[4096]; DWORD n; std::string acc;
    while (ReadFile(rd, buf, sizeof(buf), &n, nullptr) && n) {
        acc.append(buf, n); size_t p;
        while ((p = acc.find('\n')) != std::string::npos) { onLine(acc.substr(0, p)); acc.erase(0, p + 1); }
    }
    if (!acc.empty()) onLine(acc);
    WaitForSingleObject(pi.hProcess, INFINITE);
    DWORD code = 1; GetExitCodeProcess(pi.hProcess, &code);
    CloseHandle(pi.hProcess); CloseHandle(pi.hThread); CloseHandle(rd);
    return (int)code;
}

// ---------------------------------------------------------------- paquete pegado al final del exe
struct Payload { bool ok = false; uint64_t exeSize = 0, zipSize = 0; };
static std::wstring selfPath() { wchar_t b[MAX_PATH * 2]; GetModuleFileNameW(nullptr, b, MAX_PATH * 2); return b; }
static Payload findPayload() {
    Payload p; HANDLE h = CreateFileW(selfPath().c_str(), GENERIC_READ, FILE_SHARE_READ, nullptr, OPEN_EXISTING, 0, nullptr);
    if (h == INVALID_HANDLE_VALUE) return p;
    LARGE_INTEGER sz{}; GetFileSizeEx(h, &sz);
    if (sz.QuadPart > 16) {
        LARGE_INTEGER pos; pos.QuadPart = sz.QuadPart - 16; SetFilePointerEx(h, pos, nullptr, FILE_BEGIN);
        unsigned char t[16]; DWORD n = 0;
        if (ReadFile(h, t, 16, &n, nullptr) && n == 16 && memcmp(t + 8, MAGIC, 8) == 0) {
            uint64_t zs; memcpy(&zs, t, 8);
            if (zs > 0 && zs + 16 < (uint64_t)sz.QuadPart) { p.ok = true; p.zipSize = zs; p.exeSize = sz.QuadPart - 16 - zs; }
        }
    }
    CloseHandle(h); return p;
}
// Copia [offset, offset+len) del propio exe a un archivo. Si len==0 y no hay paquete, copia todo.
static bool copySelfRange(const std::wstring& dst, uint64_t offset, uint64_t len, float p0, float p1, const std::wstring& label) {
    HANDLE in = CreateFileW(selfPath().c_str(), GENERIC_READ, FILE_SHARE_READ, nullptr, OPEN_EXISTING, 0, nullptr);
    if (in == INVALID_HANDLE_VALUE) return false;
    HANDLE out = CreateFileW(dst.c_str(), GENERIC_WRITE, 0, nullptr, CREATE_ALWAYS, FILE_ATTRIBUTE_NORMAL, nullptr);
    if (out == INVALID_HANDLE_VALUE) { CloseHandle(in); return false; }
    LARGE_INTEGER pos; pos.QuadPart = (LONGLONG)offset; SetFilePointerEx(in, pos, nullptr, FILE_BEGIN);
    std::vector<char> buf(1 << 20); uint64_t done = 0; bool ok = true;
    while (done < len) {
        DWORD want = (DWORD)std::min<uint64_t>(buf.size(), len - done), n = 0, w = 0;
        if (!ReadFile(in, buf.data(), want, &n, nullptr) || n == 0) { ok = false; break; }
        if (!WriteFile(out, buf.data(), n, &w, nullptr) || w != n) { ok = false; break; }
        done += n; post(label, p0 + (p1 - p0) * (float)((double)done / (double)len));
    }
    CloseHandle(in); CloseHandle(out); return ok && done == len;
}

// ---------------------------------------------------------------- instalar / actualizar
struct Job { std::wstring dir; bool desktop, launch; Mode mode; };

static void waitForApp() {
    if (g_waitPid) {
        HANDLE h = OpenProcess(SYNCHRONIZE, FALSE, g_waitPid);
        if (h) { WaitForSingleObject(h, 30000); CloseHandle(h); }
    }
    // Si LibraShelf sigue abierta (instalación sobre una existente), se cierra.
    runCapture(L"taskkill /f /im " APP_EXE, [](const std::string&) {});
    Sleep(400);
}

static bool doInstall(const Job& j, std::wstring& err) {
    Payload pl = findPayload();
    if (!pl.ok) { err = T(L"Este instalador no contiene la aplicación.", L"This installer does not contain the application."); return false; }
    post(T(L"Preparando…", L"Preparing…"), 0.01f);
    waitForApp();
    std::error_code ec;
    fs::create_directories(j.dir, ec);
    if (ec) { err = T(L"No se pudo crear la carpeta de instalación.", L"Could not create the install folder."); return false; }
    // 1) el paquete a un zip temporal
    std::wstring zip = expand(L"%TEMP%") + L"\\LibraShelf-payload-" + std::to_wstring(GetTickCount()) + L".zip";
    if (!copySelfRange(zip, pl.exeSize, pl.zipSize, 0.02f, 0.15f, T(L"Preparando…", L"Preparing…"))) { err = T(L"No se pudo preparar el paquete.", L"Could not prepare the package."); DeleteFileW(zip.c_str()); return false; }
    // 2) borrar la versión anterior (solo programa; los datos del usuario están en otra carpeta)
    if (j.mode == M_UPDATE) { fs::remove_all(fs::path(j.dir) / L"app", ec); fs::remove_all(fs::path(j.dir) / L"runtime", ec); }
    // 3) extraer con tar.exe (viene con Windows 10/11) mostrando el avance real
    std::wstring tar = expand(L"%SystemRoot%") + L"\\System32\\tar.exe";
    int total = 0;
    runCapture(L"\"" + tar + L"\" -tf \"" + zip + L"\"", [&](const std::string&) { total++; });
    if (total <= 0) { err = T(L"El paquete está dañado.", L"The package is damaged."); DeleteFileW(zip.c_str()); return false; }
    int cur = 0;
    int rc = runCapture(L"\"" + tar + L"\" -xvf \"" + zip + L"\" -C \"" + j.dir + L"\" --strip-components=1", [&](const std::string&) {
        cur++; if (cur % 25 == 0 || cur == total) post(T(L"Copiando archivos…", L"Copying files…"), 0.15f + 0.75f * std::min(1.0f, (float)cur / (float)total));
    });
    DeleteFileW(zip.c_str());
    if (rc != 0 || !fs::exists(fs::path(j.dir) / APP_EXE)) { err = T(L"No se pudieron copiar los archivos (¿hay algún programa usando la carpeta?).", L"Could not copy the files (is a program using the folder?)."); return false; }
    // 4) el desinstalador: una copia de este programa sin el paquete
    post(T(L"Terminando…", L"Finishing…"), 0.93f);
    copySelfRange(j.dir + L"\\Uninstall.exe", 0, pl.exeSize, 0.93f, 0.94f, T(L"Terminando…", L"Finishing…"));
    // 5) accesos directos
    std::wstring exe = j.dir + L"\\" APP_EXE;
    makeLink(startMenuLnk(), exe, j.dir);
    if (j.desktop) makeLink(desktopLnk(), exe, j.dir);
    // 6) registro de "Aplicaciones instaladas"
    regSet(L"DisplayName", APP_NAME); regSet(L"DisplayVersion", APP_VERSION); regSet(L"Publisher", APP_PUBLISHER);
    regSet(L"InstallLocation", j.dir); regSet(L"DisplayIcon", exe);
    regSet(L"UninstallString", L"\"" + j.dir + L"\\Uninstall.exe\" --uninstall");
    regSetDword(L"NoModify", 1); regSetDword(L"NoRepair", 1);
    return true;
}

static void deleteSoon(const std::wstring& dir) {
    // El desinstalador no puede borrarse a sí mismo mientras corre: un .cmd espera y borra la carpeta.
    std::wstring bat = expand(L"%TEMP%") + L"\\LibraShelf-uninstall.cmd";
    std::wstring txt = L"@echo off\r\nping 127.0.0.1 -n 3 >nul\r\nrmdir /s /q \"" + dir + L"\"\r\ndel \"%~f0\"\r\n";
    HANDLE h = CreateFileW(bat.c_str(), GENERIC_WRITE, 0, nullptr, CREATE_ALWAYS, FILE_ATTRIBUTE_NORMAL, nullptr);
    if (h == INVALID_HANDLE_VALUE) return;
    std::string a; int n = WideCharToMultiByte(CP_ACP, 0, txt.c_str(), -1, nullptr, 0, nullptr, nullptr);
    a.resize(n); WideCharToMultiByte(CP_ACP, 0, txt.c_str(), -1, a.data(), n, nullptr, nullptr);
    DWORD w; WriteFile(h, a.c_str(), (DWORD)strlen(a.c_str()), &w, nullptr); CloseHandle(h);
    ShellExecuteW(nullptr, L"open", L"cmd.exe", (L"/c \"" + bat + L"\"").c_str(), nullptr, SW_HIDE);
}

// Busca la carpeta de datos como lo hace la app: LIBRASHELF_DB, o librashelf.db (hasta 3 niveles) en %APPDATA% y %LOCALAPPDATA%, o ~\\.librashelf.
static bool findDbRec(const fs::path& d, int depth, fs::path& out) {
    std::error_code ec;
    for (fs::directory_iterator it(d, fs::directory_options::skip_permission_denied, ec), end; !ec && it != end; it.increment(ec)) {
        std::error_code e2;
        if (it->is_regular_file(e2) && _wcsicmp(it->path().filename().c_str(), L"librashelf.db") == 0) { out = it->path(); return true; }
    }
    if (depth >= 3) return false;
    for (fs::directory_iterator it(d, fs::directory_options::skip_permission_denied, ec), end; !ec && it != end; it.increment(ec)) {
        std::error_code e2;
        if (it->is_directory(e2) && findDbRec(it->path(), depth + 1, out)) return true;
    }
    return false;
}

// Borra solo lo que LibraShelf crea dentro de su carpeta de datos (nunca la carpeta entera, por si es %APPDATA% o similar).
static void removeAppData() {
    std::error_code ec;
    fs::path db;
    wchar_t buf[MAX_PATH * 2];
    DWORD n = GetEnvironmentVariableW(L"LIBRASHELF_DB", buf, MAX_PATH * 2);
    if (n > 0 && n < MAX_PATH * 2 && fs::exists(buf, ec)) db = buf;
    if (db.empty()) {
        for (const wchar_t* v : {L"APPDATA", L"LOCALAPPDATA"}) {
            n = GetEnvironmentVariableW(v, buf, MAX_PATH * 2);
            if (n > 0 && n < MAX_PATH * 2 && findDbRec(buf, 0, db)) break;
        }
    }
    fs::path dir = !db.empty() ? db.parent_path() : fs::path(expand(L"%USERPROFILE%\\.librashelf"));
    if (dir.empty() || !fs::is_directory(dir, ec)) return;
    static const wchar_t* names[] = {
        L"librashelf.db", L"librashelf.db-wal", L"librashelf.db-shm", L"librashelf.db-journal", L"librashelf.db.bak-compose",
        L"meta", L"screenshots", L"achievements", L"ra", L"launch_logs", L"mod_backups", L"mod_disabled", L"steamcmd_content",
        L"discord_images.json", L"game_links.json", L"backups", L"auto_backups", L"prefs.json", L"settings.json", L"update"};
    for (auto nm : names) fs::remove_all(dir / nm, ec);
    for (auto& e : fs::directory_iterator(dir, ec)) {
        std::wstring f = e.path().filename().wstring();
        if (f.rfind(L"mod_tmp", 0) == 0) fs::remove_all(e.path(), ec);
    }
    fs::remove(dir, ec); // solo si quedó vacía
}

static bool doUninstall(const std::wstring& dir, bool removeData, std::wstring& err) {
    post(T(L"Cerrando LibraShelf…", L"Closing LibraShelf…"), 0.1f);
    runCapture(L"taskkill /f /im " APP_EXE, [](const std::string&) {});
    Sleep(500);
    std::error_code ec;
    post(T(L"Quitando accesos directos…", L"Removing shortcuts…"), 0.4f);
    DeleteFileW(startMenuLnk().c_str()); DeleteFileW(desktopLnk().c_str());
    RegDeleteTreeW(HKEY_CURRENT_USER, UNINSTALL_KEY);
    if (removeData) { post(T(L"Borrando ajustes y datos…", L"Removing settings and data…"), 0.65f); removeAppData(); }
    post(T(L"Borrando archivos…", L"Removing files…"), 0.85f);
    // todo menos este mismo exe, que se borra al salir
    for (auto& e : fs::directory_iterator(dir, ec)) { if (_wcsicmp(e.path().filename().c_str(), L"Uninstall.exe") != 0) fs::remove_all(e.path(), ec); }
    post(T(L"Listo", L"Done"), 1.0f);
    deleteSoon(dir);
    (void)err; return true;
}

static DWORD WINAPI worker(LPVOID p) {
    Job* j = (Job*)p; std::wstring err; bool ok;
    CoInitializeEx(nullptr, COINIT_APARTMENTTHREADED);
    if (j->mode == M_UNINSTALL) ok = doUninstall(j->dir, j->desktop /* aquí: borrar datos */, err);
    else ok = doInstall(*j, err);
    CoUninitialize();
    g_busy = false;
    if (!ok) { g_failed = true; g_done = true; post(err, 0.0f); }
    else {
        g_done = true;
        if (j->mode != M_UNINSTALL) {
            post(T(L"Listo", L"Done"), 1.0f);
            if (j->launch) { Sleep(500); ShellExecuteW(nullptr, L"open", (j->dir + L"\\" APP_EXE).c_str(), nullptr, j->dir.c_str(), SW_SHOWNORMAL); PostMessageW(g_wnd, WM_CLOSE, 0, 0); }
        } else post(T(L"LibraShelf se ha desinstalado.", L"LibraShelf has been uninstalled."), 1.0f);
    }
    if (g_wnd) PostMessageW(g_wnd, WM_APP + 1, 0, 0);
    delete j; return 0;
}

// ---------------------------------------------------------------- interfaz
static const int W = 620, H = 400;   // área cliente lógica

static void layout() {
    g_ctl.clear();
    auto add = [&](int id, Kind k, int x, int y, int w, int h, std::wstring t, bool chk = false, bool en = true) {
        Ctl c; c.id = id; c.kind = k; c.r = {S(x), S(y), S(x + w), S(y + h)}; c.text = t; c.checked = chk; c.enabled = en; g_ctl.push_back(c); };
    if (g_mode == M_UNINSTALL) {
        add(ID_DATA, K_CHECK, 24, 130, 500, 24, T(L"Borrar también mi biblioteca, ajustes y datos (no se puede deshacer)", L"Also delete my library, settings and data (cannot be undone)"));
        add(ID_CANCEL, K_SECOND, W - 24 - 120 - 12 - 120, 332, 120, 40, T(L"Cancelar", L"Cancel"));
        add(ID_PRIMARY, K_PRIMARY, W - 24 - 120, 332, 120, 40, T(L"Desinstalar", L"Uninstall"));
    } else {
        bool upd = g_mode == M_UPDATE;
        add(ID_BROWSE, K_SECOND, W - 24 - 88, 128, 88, 34, T(L"Examinar…", L"Browse…"), false, !upd);
        add(ID_DESK, K_CHECK, 24, 180, 500, 24, T(L"Crear un acceso directo en el escritorio", L"Create a desktop shortcut"), upd ? g_hadDesktopLnk : true, !upd);
        add(ID_LAUNCH, K_CHECK, 24, 212, 500, 24, T(L"Abrir LibraShelf al terminar", L"Launch LibraShelf when finished"), true);
        add(ID_PRIMARY, K_PRIMARY, W - 24 - 120, 332, 120, 40, upd ? T(L"Actualizar", L"Update") : T(L"Instalar", L"Install"));
    }
}

static void placeEdit() {
    if (!g_edit) return;
    int bx = S(24), by = S(128), bw = S(W - 24 - 88 - 12 - 24), bh = S(34);
    g_editBox = {bx, by, bx + bw, by + bh};
    SetWindowPos(g_edit, nullptr, bx + S(10), by + S(7), bw - S(20), bh - S(12), SWP_NOZORDER);
}

static void fillRound(HDC dc, RECT r, int rad, COLORREF fill, COLORREF line) {
    HBRUSH b = CreateSolidBrush(fill); HPEN p = CreatePen(PS_SOLID, 1, line);
    HGDIOBJ ob = SelectObject(dc, b), op = SelectObject(dc, p);
    RoundRect(dc, r.left, r.top, r.right, r.bottom, rad * 2, rad * 2);
    SelectObject(dc, ob); SelectObject(dc, op); DeleteObject(b); DeleteObject(p);
}
static void text(HDC dc, const std::wstring& t, RECT r, HFONT f, COLORREF c, UINT fmt) {
    SelectObject(dc, f); SetTextColor(dc, c); SetBkMode(dc, TRANSPARENT); DrawTextW(dc, t.c_str(), -1, &r, fmt | DT_NOPREFIX);
}

static void paint(HDC dc, RECT cr) {
    HBRUSH bg = CreateSolidBrush(C_BG); FillRect(dc, &cr, bg); DeleteObject(bg);
    int barTop = S(310);
    RECT bar = {0, barTop, cr.right, cr.bottom}; HBRUSH bb = CreateSolidBrush(C_BAR); FillRect(dc, &bar, bb); DeleteObject(bb);
    // títulos
    std::wstring title = g_mode == M_UNINSTALL ? std::wstring(T(L"Desinstalar ", L"Remove ")) + APP_NAME : std::wstring(APP_NAME) + L" " + APP_VERSION;
    text(dc, title, {S(24), S(20), S(W - 24), S(56)}, g_fTitle, C_TEXT, DT_LEFT | DT_SINGLELINE | DT_VCENTER);
    std::wstring sub = g_mode == M_UNINSTALL ? g_dir
        : g_mode == M_UPDATE ? T(L"Instala esta actualización sin cambiar tus ajustes. LibraShelf se reiniciará después.", L"Install this update without changing your settings. LibraShelf will restart afterwards.")
        : T(L"Instala LibraShelf en tu equipo. No hace falta ser administrador.", L"Install LibraShelf on your computer. No administrator needed.");
    text(dc, sub, {S(24), S(58), S(W - 24), S(84)}, g_fText, C_MUTED, DT_LEFT | DT_SINGLELINE | DT_VCENTER | DT_PATH_ELLIPSIS);
    if (g_mode != M_UNINSTALL) {
        text(dc, T(L"Ubicación de instalación", L"Install location"), {S(24), S(100), S(W - 24), S(124)}, g_fText, g_mode == M_UPDATE ? C_DIS : C_TEXT, DT_LEFT | DT_SINGLELINE | DT_VCENTER);
        fillRound(dc, g_editBox, 4, C_BOX, C_LINE);
    }
    // controles
    for (auto& c : g_ctl) {
        if (!c.visible) continue;
        bool hov = g_hover == c.id && c.enabled, prs = g_press == c.id && c.enabled;
        if (c.kind == K_PRIMARY || c.kind == K_SECOND) {
            COLORREF fill, tc;
            if (c.kind == K_PRIMARY) { fill = !c.enabled ? C_BTN2 : (hov ? C_ACC_H : C_ACC); tc = c.enabled ? C_ACC_TXT : C_DIS; }
            else { fill = !c.enabled ? C_BTN2 : (hov ? C_BTN2_H : C_BTN2); tc = c.enabled ? C_TEXT : C_DIS; }
            RECT r = c.r; if (prs) InflateRect(&r, -S(1), -S(1));
            fillRound(dc, r, 8, fill, fill);
            text(dc, c.text, r, g_fText, tc, DT_CENTER | DT_SINGLELINE | DT_VCENTER);
        } else {
            int bs = S(18); RECT b = {c.r.left, c.r.top + (c.r.bottom - c.r.top - bs) / 2, c.r.left + bs, c.r.top + (c.r.bottom - c.r.top - bs) / 2 + bs};
            COLORREF tc = c.enabled ? C_TEXT : C_DIS;
            if (c.checked) {
                COLORREF f = c.enabled ? C_ACC : C_DIS; fillRound(dc, b, 4, f, f);
                HPEN p = CreatePen(PS_SOLID, std::max(2, S(2)), C_ACC_TXT); HGDIOBJ op = SelectObject(dc, p);
                MoveToEx(dc, b.left + S(4), b.top + S(9), nullptr); LineTo(dc, b.left + S(8), b.top + S(13)); LineTo(dc, b.left + S(14), b.top + S(5));
                SelectObject(dc, op); DeleteObject(p);
            } else fillRound(dc, b, 4, hov ? C_BOX : C_BG, c.enabled ? RGB(160, 160, 160) : C_DIS);
            RECT tr = {b.right + S(12), c.r.top, c.r.right, c.r.bottom};
            text(dc, c.text, tr, g_fText, tc, DT_LEFT | DT_SINGLELINE | DT_VCENTER);
        }
    }
    // estado y progreso en la barra inferior
    RECT st = {S(24), S(332), S(W - 24 - 120 - 24), S(358)};
    text(dc, g_status.empty() ? std::wstring(T(L"Listo para instalar", L"Ready")) : g_status, st, g_fText, g_failed ? RGB(255, 140, 140) : C_TEXT, DT_LEFT | DT_SINGLELINE | DT_VCENTER | DT_END_ELLIPSIS);
    int tx = S(24), tw = S(W - 24 - 120 - 24 - 24), ty = S(364), th = std::max(2, S(3));
    RECT track = {tx, ty, tx + tw, ty + th}; HBRUSH t1 = CreateSolidBrush(RGB(70, 70, 70)); FillRect(dc, &track, t1); DeleteObject(t1);
    if (g_progress > 0) { RECT f = track; f.right = tx + (int)(tw * std::min(1.0f, g_progress)); HBRUSH t2 = CreateSolidBrush(C_ACC); FillRect(dc, &f, t2); DeleteObject(t2); }
}

static int hit(int x, int y) { POINT p{x, y}; for (auto& c : g_ctl) if (c.visible && PtInRect(&c.r, p)) return c.id; return 0; }

static std::wstring editText() { wchar_t b[2048]; GetWindowTextW(g_edit, b, 2048); return b; }

static void browse() {
    IFileOpenDialog* d = nullptr;
    if (FAILED(CoCreateInstance(CLSID_FileOpenDialog, nullptr, CLSCTX_INPROC_SERVER, IID_IFileOpenDialog, (void**)&d))) return;
    DWORD o = 0; d->GetOptions(&o); d->SetOptions(o | FOS_PICKFOLDERS | FOS_FORCEFILESYSTEM);
    d->SetTitle(T(L"Elige la carpeta de instalación", L"Choose the install folder"));
    if (SUCCEEDED(d->Show(g_wnd))) {
        IShellItem* it = nullptr;
        if (SUCCEEDED(d->GetResult(&it))) {
            PWSTR p = nullptr;
            if (SUCCEEDED(it->GetDisplayName(SIGDN_FILESYSPATH, &p))) {
                std::wstring s = p; if (_wcsicmp(fs::path(s).filename().c_str(), APP_NAME) != 0) s += L"\\" APP_NAME;
                SetWindowTextW(g_edit, s.c_str());
            }
            CoTaskMemFree(p); it->Release();
        }
    }
    d->Release();
}

static void start() {
    if (g_busy) return;
    g_busy = true; g_failed = false; g_status.clear(); g_progress = 0;
    Job* j = new Job{L"", false, true, g_mode};
    if (g_mode == M_UNINSTALL) { j->dir = g_dir; j->desktop = C(ID_DATA)->checked; }
    else { j->dir = g_mode == M_UPDATE ? g_dir : editText(); j->desktop = C(ID_DESK)->checked; j->launch = C(ID_LAUNCH)->checked; }
    for (auto& c : g_ctl) if (c.id != ID_LAUNCH) c.enabled = false;
    if (g_edit) EnableWindow(g_edit, FALSE);
    if (C(ID_PRIMARY)) C(ID_PRIMARY)->enabled = false;
    InvalidateRect(g_wnd, nullptr, FALSE);
    HANDLE h = CreateThread(nullptr, 0, worker, j, 0, nullptr); if (h) CloseHandle(h);
}

static void click(int id) {
    Ctl* c = C(id); if (!c || !c->enabled) return;
    switch (id) {
        case ID_BROWSE: browse(); break;
        case ID_DESK: case ID_LAUNCH: case ID_DATA: c->checked = !c->checked; break;
        case ID_CANCEL: PostMessageW(g_wnd, WM_CLOSE, 0, 0); break;
        case ID_PRIMARY:
            if (g_done && !g_failed) PostMessageW(g_wnd, WM_CLOSE, 0, 0);
            else start();
            break;
    }
    InvalidateRect(g_wnd, nullptr, FALSE);
}

static LRESULT CALLBACK wndProc(HWND h, UINT m, WPARAM w, LPARAM l) {
    switch (m) {
    case WM_CREATE: {
        BOOL dark = TRUE; DwmSetWindowAttribute(h, 20, &dark, sizeof(dark));
        COLORREF cap = C_BG; DwmSetWindowAttribute(h, 35, &cap, sizeof(cap));
        COLORREF txt = C_TEXT; DwmSetWindowAttribute(h, 36, &txt, sizeof(txt));
        if (g_mode != M_UNINSTALL) {
            g_edit = CreateWindowExW(0, L"EDIT", g_dir.c_str(), WS_CHILD | WS_VISIBLE | ES_AUTOHSCROLL | (g_mode == M_UPDATE ? ES_READONLY : 0), 0, 0, 10, 10, h, nullptr, nullptr, nullptr);
            SendMessageW(g_edit, WM_SETFONT, (WPARAM)g_fText, TRUE);
            if (g_mode == M_UPDATE) EnableWindow(g_edit, FALSE);
        }
        layout(); placeEdit();
        if (g_auto) SetTimer(h, 1, 300, nullptr);
        return 0; }
    case WM_TIMER: KillTimer(h, 1); start(); return 0;
    case WM_ERASEBKGND: return 1;
    case WM_PAINT: {
        PAINTSTRUCT ps; HDC dc = BeginPaint(h, &ps); RECT cr; GetClientRect(h, &cr);
        HDC mem = CreateCompatibleDC(dc); HBITMAP bmp = CreateCompatibleBitmap(dc, cr.right, cr.bottom); HGDIOBJ old = SelectObject(mem, bmp);
        paint(mem, cr); BitBlt(dc, 0, 0, cr.right, cr.bottom, mem, 0, 0, SRCCOPY);
        SelectObject(mem, old); DeleteObject(bmp); DeleteDC(mem); EndPaint(h, &ps); return 0; }
    case WM_CTLCOLOREDIT: case WM_CTLCOLORSTATIC: {
        HDC dc = (HDC)w; SetBkColor(dc, C_BOX); SetTextColor(dc, g_mode == M_UPDATE || g_busy ? C_DIS : C_TEXT); return (LRESULT)g_brEdit; }
    case WM_MOUSEMOVE: {
        int id = hit(GET_X_LPARAM(l), GET_Y_LPARAM(l));
        if (id != g_hover) { g_hover = id; InvalidateRect(h, nullptr, FALSE); }
        TRACKMOUSEEVENT t{sizeof(t), TME_LEAVE, h, 0}; TrackMouseEvent(&t); return 0; }
    case WM_MOUSELEAVE: g_hover = 0; InvalidateRect(h, nullptr, FALSE); return 0;
    case WM_SETCURSOR: {
        POINT p; GetCursorPos(&p); ScreenToClient(h, &p); Ctl* c = C(hit(p.x, p.y));
        if (c && c->enabled && LOWORD(l) == HTCLIENT) { SetCursor(LoadCursor(nullptr, IDC_HAND)); return TRUE; }
        break; }
    case WM_LBUTTONDOWN: g_press = hit(GET_X_LPARAM(l), GET_Y_LPARAM(l)); SetCapture(h); InvalidateRect(h, nullptr, FALSE); return 0;
    case WM_LBUTTONUP: { ReleaseCapture(); int id = hit(GET_X_LPARAM(l), GET_Y_LPARAM(l)); int p = g_press; g_press = 0; InvalidateRect(h, nullptr, FALSE); if (id && id == p) click(id); return 0; }
    case WM_KEYDOWN:
        if (w == VK_RETURN) { click(ID_PRIMARY); return 0; }
        if (w == VK_ESCAPE && !g_busy) { PostMessageW(h, WM_CLOSE, 0, 0); return 0; }
        break;
    case WM_APP + 1:
        if (C(ID_PRIMARY)) {
            Ctl* p = C(ID_PRIMARY); p->enabled = true;
            if (g_failed) { p->text = T(L"Reintentar", L"Retry"); for (auto& c : g_ctl) c.enabled = !(g_mode == M_UPDATE && (c.id == ID_BROWSE || c.id == ID_DESK)); if (g_edit && g_mode != M_UPDATE) EnableWindow(g_edit, TRUE); g_done = false; }
            else p->text = T(L"Cerrar", L"Close");
            if (g_mode == M_UNINSTALL && !g_failed) { if (C(ID_CANCEL)) C(ID_CANCEL)->visible = false; if (C(ID_DATA)) C(ID_DATA)->enabled = false; }
        }
        InvalidateRect(h, nullptr, FALSE); return 0;
    case WM_CLOSE: if (g_busy) return 0; DestroyWindow(h); return 0;
    case WM_DESTROY: PostQuitMessage(0); return 0;
    }
    return DefWindowProcW(h, m, w, l);
}

// ---------------------------------------------------------------- arranque
int WINAPI wWinMain(HINSTANCE hi, HINSTANCE, PWSTR, int) {
    CoInitializeEx(nullptr, COINIT_APARTMENTTHREADED);
    SetProcessDPIAware();
    HDC sdc = GetDC(nullptr); g_scale = GetDeviceCaps(sdc, LOGPIXELSX) / 96.0f; ReleaseDC(nullptr, sdc);
    g_es = PRIMARYLANGID(GetUserDefaultUILanguage()) == LANG_SPANISH;

    int argc = 0; LPWSTR* argv = CommandLineToArgvW(GetCommandLineW(), &argc);
    bool forceUpdate = false, uninstall = false;
    for (int i = 1; i < argc; i++) {
        std::wstring a = argv[i];
        if (a == L"--uninstall") uninstall = true;
        else if (a == L"--update") forceUpdate = true;
        else if (a == L"--auto") g_auto = true;
        else if (a == L"--wait-pid" && i + 1 < argc) g_waitPid = (DWORD)_wtoi(argv[++i]);
    }
    LocalFree(argv);

    std::wstring prev = regGet(L"InstallLocation");
    bool hasPrev = !prev.empty() && fs::exists(fs::path(prev) / APP_EXE);
    if (uninstall) {
        g_mode = M_UNINSTALL;
        g_dir = hasPrev ? prev : fs::path(selfPath()).parent_path().wstring();
    } else if (hasPrev) {
        g_mode = M_UPDATE; g_dir = prev; g_hadDesktopLnk = fs::exists(desktopLnk());
    } else {
        g_mode = M_INSTALL; g_dir = knownFolder(FOLDERID_LocalAppData) + L"\\Programs\\" APP_NAME;
        (void)forceUpdate;   // sin instalación previa, --update se comporta como una instalación normal
    }

    LOGFONTW lf{}; lf.lfCharSet = DEFAULT_CHARSET; lf.lfQuality = CLEARTYPE_QUALITY; wcscpy(lf.lfFaceName, L"Segoe UI");
    lf.lfHeight = -S(15); lf.lfWeight = FW_NORMAL; g_fText = CreateFontIndirectW(&lf);
    lf.lfHeight = -S(24); lf.lfWeight = FW_SEMIBOLD; g_fTitle = CreateFontIndirectW(&lf);
    lf.lfHeight = -S(13); lf.lfWeight = FW_NORMAL; g_fSmall = CreateFontIndirectW(&lf);
    g_brEdit = CreateSolidBrush(C_BOX);

    WNDCLASSW wc{}; wc.lpfnWndProc = wndProc; wc.hInstance = hi; wc.lpszClassName = L"LibraShelfSetup";
    wc.hCursor = LoadCursor(nullptr, IDC_ARROW); wc.hIcon = LoadIcon(hi, MAKEINTRESOURCE(1)); wc.hbrBackground = nullptr;
    RegisterClassW(&wc);
    std::wstring cap = g_mode == M_UNINSTALL ? std::wstring(T(L"Desinstalar ", L"Uninstall ")) + APP_NAME
        : g_mode == M_UPDATE ? std::wstring(APP_NAME) + T(L" - Actualización", L" Update") : std::wstring(APP_NAME) + T(L" - Instalación", L" Setup");
    DWORD style = WS_OVERLAPPED | WS_CAPTION | WS_SYSMENU | WS_MINIMIZEBOX;
    RECT rc = {0, 0, S(W), S(H)};
    AdjustWindowRect(&rc, style, FALSE);
    int ww = rc.right - rc.left, wh = rc.bottom - rc.top;
    int sx = GetSystemMetrics(SM_CXSCREEN), sy = GetSystemMetrics(SM_CYSCREEN);
    g_wnd = CreateWindowExW(0, wc.lpszClassName, cap.c_str(), style, (sx - ww) / 2, (sy - wh) / 2, ww, wh, nullptr, nullptr, hi, nullptr);
    if (!g_wnd) return 1;
    ShowWindow(g_wnd, SW_SHOW); UpdateWindow(g_wnd);
    MSG msg; while (GetMessageW(&msg, nullptr, 0, 0)) { TranslateMessage(&msg); DispatchMessageW(&msg); }
    CoUninitialize();
    return 0;
}
