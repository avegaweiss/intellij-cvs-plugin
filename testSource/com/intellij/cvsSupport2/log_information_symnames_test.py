"""离线运行真实 LogInformation：按 revision 建索引后，getSymNamesForRevision 的结果与原线性扫描一致（issue #4）。"""
import os
from pathlib import Path
import subprocess
import tempfile

ROOT = Path(os.environ.get("CVS_TEST_ROOT", Path(__file__).resolve().parents[4]))
JAVA = Path(os.environ["JAVA_HOME"]) / "bin"
IDE_LIB = Path(os.environ.get("CVS_IDEA_LIB", Path.home() / "Applications/IntelliJ IDEA.app/Contents/lib"))

with tempfile.TemporaryDirectory(prefix="cvs-log-symnames-") as tmp_name:
    tmp = Path(tmp_name)
    harness = tmp / "LogInformationSymNamesTest.java"
    harness.write_text(r'''
import java.util.*;
import org.netbeans.lib.cvsclient.command.log.LogInformation;
import org.netbeans.lib.cvsclient.command.log.SymbolicName;
public class LogInformationSymNamesTest {
 static List<String> names(List<SymbolicName> list) {
  List<String> result = new ArrayList<>();
  for (SymbolicName name : list) result.add(name.getName() + "@" + name.getRevision());
  return result;
 }
 static void check(boolean ok, String message) { if (!ok) throw new AssertionError(message); }
 public static void main(String[] args) {
  LogInformation log = new LogInformation();
  log.addSymbolicName("REL_1", "1.2");
  log.addSymbolicName("BRANCH_A", "1.2.0.2");
  log.addSymbolicName("REL_1_FINAL", "1.2");
  log.addSymbolicName("REL_0", "1.1");
  List<String> same = names(log.getSymNamesForRevision("1.2"));
  check(same.equals(List.of("REL_1@1.2", "REL_1_FINAL@1.2")), "同一 revision 多个标签应按出现顺序全部返回，实际 " + same);
  check(names(log.getSymNamesForRevision("1.2.0.2")).equals(List.of("BRANCH_A@1.2.0.2")), "分支标签应能按其 revision 查到");
  check(log.getSymNamesForRevision("1.3").isEmpty(), "没有标签的 revision 应返回空列表");
  check(log.getSymNamesForRevision(null).isEmpty(), "null revision 应返回空列表");
  check(log.getAllSymbolicNames().size() == 4, "全部标签数应为 4");
  check(log.getSymName("REL_0").getRevision().equals("1.1"), "按名查找应不受索引影响");
  try {
   log.getSymNamesForRevision("1.2").clear();
   throw new AssertionError("返回值不应允许改写内部索引");
  } catch (UnsupportedOperationException expected) {}
  check(log.getSymNamesForRevision("1.2").size() == 2, "内部索引不应被调用方改动");
  check(new LogInformation().getSymNamesForRevision("1.1").isEmpty(), "没有任何标签时应返回空列表");
  System.out.println("LogInformation.getSymNamesForRevision: OK " + same);
 }
}
''', encoding="utf-8")
    classpath = str(IDE_LIB / "*")
    subprocess.run([str(JAVA / "javac"), "--release", "17", "-encoding", "UTF-8", "-cp", classpath,
                    "-sourcepath", str(ROOT / "javacvs-src"), "-implicit:class", "-d", str(tmp), str(harness)], check=True)
    subprocess.run([str(JAVA / "java"), "-cp", str(tmp) + os.pathsep + classpath, "LogInformationSymNamesTest"], check=True, timeout=60)
