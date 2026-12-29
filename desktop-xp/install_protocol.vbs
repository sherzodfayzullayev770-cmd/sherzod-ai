' SWER-AI: swerai:// havolasini Windows XP ga ro'yxatdan o'tkazadi.
Option Explicit

Dim sh, fso, dir, cmd
Set sh = CreateObject("WScript.Shell")
Set fso = CreateObject("Scripting.FileSystemObject")
dir = fso.GetParentFolderName(WScript.ScriptFullName)
cmd = "wscript.exe """ & dir & "\open_app.vbs"" ""%1"""

On Error Resume Next
sh.RegWrite "HKCU\Software\Classes\swerai\", "URL:SWER-AI Protocol", "REG_SZ"
sh.RegWrite "HKCU\Software\Classes\swerai\URL Protocol", "", "REG_SZ"
sh.RegWrite "HKCU\Software\Classes\swerai\shell\open\command\", cmd, "REG_SZ"
If Err.Number <> 0 Then
  MsgBox "SWER-AI ni o'rnatib bo'lmadi: " & Err.Description, 48, "SWER-AI"
  WScript.Quit 1
End If
On Error GoTo 0

MsgBox "SWER-AI tayyor!" & vbCrLf & vbCrLf & _
       "Endi SWER-AI.html dagi buyruqlar Notepad, Kalkulyator, Paint, " & vbCrLf & _
       "Chrome, Supermium kabi dasturlarni ochadi." & vbCrLf & vbCrLf & _
       "Chrome/Supermium birinchi marta ""Open SWER-AI?"" deb so'rasa, " & vbCrLf & _
       """Always open..."" ni belgilab, ""OK"" ni bosing.", 64, "SWER-AI"
