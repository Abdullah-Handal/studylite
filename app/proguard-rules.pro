# ModRouter finds native activity screens by class name (mod.<modname>.ModFragment).
-keep class com.teknorasoft.studylite.mod.**.ModFragment { <init>(); }
# ScreenActivity creates fragments from their class name.
-keep class * extends androidx.fragment.app.Fragment { <init>(); }
