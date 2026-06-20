import java.io.*;
import java.util.*;

public class Main {

    private static List<String> parseCommand(String input) {
        List<String> parts = new ArrayList<>();
        StringBuilder current = new StringBuilder();

        boolean inSingleQuote = false;
        boolean inDoubleQuote = false;

        for (int i = 0; i < input.length(); i++) {
            char c = input.charAt(i);

            if (c == '\\' && inDoubleQuote) {
                if (i + 1 < input.length()) {
                    char next = input.charAt(i + 1);

                    if (next == '\\' || next == '"') {
                        current.append(next);
                        i++;
                    } else {
                        current.append('\\');
                    }
                } else {
                    current.append('\\');
                }
            } else if (c == '\\' && !inSingleQuote && !inDoubleQuote) {
                if (i + 1 < input.length()) {
                    current.append(input.charAt(i + 1));
                    i++;
                }
            } else if (c == '\'' && !inDoubleQuote) {
                inSingleQuote = !inSingleQuote;
            } else if (c == '"' && !inSingleQuote) {
                inDoubleQuote = !inDoubleQuote;
            } else if (Character.isWhitespace(c) && !inSingleQuote && !inDoubleQuote) {

                if (current.length() > 0) {
                    parts.add(current.toString());
                    current.setLength(0);
                }
            } else {
                current.append(c);
            }
        }

        if (current.length() > 0) {
            parts.add(current.toString());
        }

        return parts;
    }

    private static String findExecutable(String cmd) {
        String path = System.getenv("PATH");

        if (path == null) {
            return null;
        }

        String[] dirs = path.split(File.pathSeparator);

        for (String dir : dirs) {
            File file = new File(dir, cmd);

            if (file.exists() && file.canExecute()) {
                return file.getAbsolutePath();
            }
        }

        return null;
    }

    public static void main(String[] args) throws Exception {
        Scanner sc = new Scanner(System.in);

        File currentDirectory = new File(System.getProperty("user.dir"));

        while (true) {
            System.out.print("$ ");
            System.out.flush();

            if (!sc.hasNextLine()) {
                break;
            }

            String input = sc.nextLine();

            // exit builtin
            if (input.equals("exit")) {
                break;
            }

            // echo builtin
            else if (input.startsWith("echo ")) {
                List<String> parts = parseCommand(input);

                for (int i = 1; i < parts.size(); i++) {
                    if (i > 1) System.out.print(" ");
                    System.out.print(parts.get(i));
                }
                System.out.println();
            }

            // pwd builtin
            else if (input.equals("pwd")) {
                System.out.println(currentDirectory.getAbsolutePath());
            }

            // cd builtin
            else if (input.startsWith("cd ")) {
                String path = input.substring(3).trim();

                File targetDir;

                if (path.equals("~")) {
                    targetDir = new File(System.getenv("HOME"));
                } else if (path.startsWith("/")) {
                    targetDir = new File(path);
                } else {
                    targetDir = new File(currentDirectory, path);
                }

                targetDir = targetDir.getCanonicalFile();

                if (targetDir.exists() && targetDir.isDirectory()) {
                    currentDirectory = targetDir;
                } else {
                    System.out.println("cd: " + path + ": No such file or directory");
                }
            }

            // type builtin
            else if (input.startsWith("type ")) {
                String cmd = input.substring(5).trim();

                if (cmd.equals("echo")
                        || cmd.equals("exit")
                        || cmd.equals("type")
                        || cmd.equals("pwd")
                        || cmd.equals("cd")) {

                    System.out.println(cmd + " is a shell builtin");
                } else {
                    String executable = findExecutable(cmd);

                    if (executable != null) {
                        System.out.println(cmd + " is " + executable);
                    } else {
                        System.out.println(cmd + ": not found");
                    }
                }
            }

            // external commands
            else {
                List<String> parts = parseCommand(input);
                String cmd = parts.get(0);

                String executable = findExecutable(cmd);

                if (executable == null) {
                    System.out.println(cmd + ": command not found");
                    continue;
                }

                List<String> command = new ArrayList<>();
                command.add(cmd);

                for (int i = 1; i < parts.size(); i++) {
                    command.add(parts.get(i));
                }

                ProcessBuilder pb = new ProcessBuilder(command);
                pb.directory(currentDirectory);
                pb.inheritIO();

                Process p = pb.start();
                p.waitFor();
            }
        }

        sc.close();
    }
}
