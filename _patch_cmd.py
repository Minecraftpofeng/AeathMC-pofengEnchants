p = r"src/main/java/com/ecoclone/command/EcoEnchantsCommand.java"
s = open(p, encoding="utf-8").read()
s = s.replace('case "attrs" -> {', 'case "attrs", "elements" -> {')
s = s.replace('&e/aeath attrs [玩家] &7- 查看玩家身上的属性汇总', '&e/aeath attrs [玩家] &7- 查看玩家身上的元素强度（别名 /aeath elements）')
s = s.replace('"&6" + target.getName() + " 的属性总览 Attributes:"', '"&6" + target.getName() + " 的元素总览 Elements:"')
open(p, "w", encoding="utf-8", newline="\n").write(s)
print("patched")
