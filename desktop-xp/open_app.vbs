' SWER-AI: swerai://open?app=notepad havolasini bajaradi (Windows XP, WScript).
Option Explicit

Dim sh, fso, arg, act, q, i, cmd, label
Set sh = CreateObject("WScript.Shell")
Set fso = CreateObject("Scripting.FileSystemObject")

arg = ""
If WScript.Arguments.Count > 0 Then arg = WScript.Arguments(0)
act = ""
q = InStr(1, arg, "app=", 1)
If q > 0 Then
  act = Mid(arg, q + 4)
  i = InStr(act, "&")
  If i > 0 Then act = Left(act, i - 1)
End If
act = LCase(Trim(act))

cmd = ""
label = act

Select Case act
  Case "notepad"
    label = "Notepad"
    cmd = "notepad.exe"
  Case "calc"
    label = "Kalkulyator"
    cmd = "calc.exe"
  Case "paint"
    label = "Paint"
    cmd = "mspaint.exe"
  Case "explorer"
    label = "Explorer"
    cmd = "explorer.exe"
  Case "cmd"
    label = "Buyruq satri"
    cmd = "cmd.exe"
  Case "wordpad"
    label = "WordPad"
    cmd = "write.exe"
  Case "taskmgr"
    label = "Vazifalar menejeri"
    cmd = "taskmgr.exe"
  Case "control"
    label = "Boshqaruv paneli"
    cmd = "control.exe"
  Case "winmine"
    label = "Saper"
    cmd = "winmine.exe"
  Case "charmap"
    label = "Belgilar jadvali"
    cmd = "charmap.exe"
  Case "chrome"
    label = "Chrome"
    cmd = FindBrowser("chrome.exe")
  Case "supermium"
    label = "Supermium"
    cmd = FindBrowser("supermium.exe")
  Case "startmenu"
    On Error Resume Next
    sh.SendKeys "^{ESC}"
    WScript.Quit 0
  Case Else
    MsgBox "SWER-AI: noma'lum buyruq: " & act, 48, "SWER-AI"
    WScript.Quit 1
End Select

If cmd = "" Then
  MsgBox label & " topilmadi. Dastur kompyuterga o'rnatilganini tekshiring.", 48, "SWER-AI"
  WScript.Quit 1
End If

On Error Resume Next
sh.Run """" & cmd & """", 1, False
If Err.Number <> 0 Then
  Err.Clear
  sh.Run cmd, 1, False
End If
If Err.Number <> 0 Then
  MsgBox label & " topilmadi yoki ochib bo'lmadi." & vbCrLf & _
         "Kompyuterda o'rnatilganini tekshiring: " & cmd, 48, "SWER-AI"
End If
WScript.Quit 0

Function FindBrowser(exe)
  Dim paths, p, key
  paths = Array( _
    "C:\Program Files\Supermium\" & exe, _
    "C:\Program Files\Supermium\Application\" & exe, _
    "C:\Program Files (x86)\Supermium\" & exe, _
    "C:\Program Files (x86)\Supermium\Application\" & exe, _
    "C:\Supermium\" & exe, _
    "%ProgramFiles%\Supermium\" & exe, _
    "%ProgramFiles%\Supermium\Application\" & exe, _
    "C:\Program Files\Google\Chrome\Application\" & exe, _
    "C:\Program Files (x86)\Google\Chrome\Application\" & exe, _
    "%ProgramFiles%\Google\Chrome\Application\" & exe, _
    "%LocalAppData%\Google\Chrome\Application\" & exe, _
    "%LocalAppData%\Supermium\Application\" & exe)
  For Each p In paths
    p = sh.ExpandEnvironmentStrings(p)
    If fso.FileExists(p) Then
      FindBrowser = p
      Exit Function
    End If
  Next

  On Error Resume Next
  key = "HKLM\SOFTWARE\Microsoft\Windows\CurrentVersion\App Paths\" & exe & "\"
  p = sh.RegRead(key)
  If Err.Number = 0 Then
    If fso.FileExists(p) Then
      FindBrowser = p
      Exit Function
    End If
  End If
  Err.Clear
  key = "HKCU\SOFTWARE\Microsoft\Windows\CurrentVersion\App Paths\" & exe & "\"
  p = sh.RegRead(key)
  If Err.Number = 0 Then
    If fso.FileExists(p) Then
      FindBrowser = p
      Exit Function
    End If
  End If
  Err.Clear

  ' PATH or boshqa joyda bo'lsa, nomi bilan urinamiz
  FindBrowser = exe
End Function
