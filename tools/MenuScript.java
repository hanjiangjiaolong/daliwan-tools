import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Collection;

/** 打印右键菜单安装脚本，用于人工核对（不写注册表）。 */
public class MenuScript {
    public static void main(String[] args) throws Exception {
        Class<?> type = Class.forName("com.daliwan.tool.core.shell.ContextMenuIntegration");
        String group = args.length > 0 ? args[0] : "TO_PDF_ACTIONS";
        Field field = type.getField(group);
        Collection<?> verbs = (Collection<?>) field.get(null);
        Method install = type.getDeclaredMethod("installScript", Collection.class,
                String.class, String.class, boolean.class);
        install.setAccessible(true);
        String prefix = "\"C:/Tools/大力丸.exe\"";
        String script = (String) install.invoke(null, verbs, prefix, "C:/Tools/大力丸.exe,0", true);
        System.out.println(script);
    }
}
