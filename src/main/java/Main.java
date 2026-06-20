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

                int redirectIndex = -1;
                for (int i = 0; i < parts.size(); i++) {
                    if (parts.get(i).equals(">") || parts.get(i).equals("1>")) {
                        redirectIndex = i;
                        break;
                    }
                }

                StringBuilder output = new StringBuilder();

                int end = (redirectIndex == -1) ? parts.size() : redirectIndex;

                for (int i = 1; i < end; i++) {
                    if (i > 1) output.append(" ");
                    output.append(parts.get(i));
                }

                if (redirectIndex != -1) {
                    java.nio.file.Files.writeString(
                            java.nio.file.Paths.get(parts.get(redirectIndex + 1)),
                            output.toString() + System.lineSeparator());
                } else {
                    System.out.println(output);
                }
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

                File outputFile = null;

                int redirectIndex = -1;
                for (int i = 0; i < parts.size(); i++) {
                    if (parts.get(i).equals(">") || parts.get(i).equals("1>")) {
                        redirectIndex = i;
                        break;
                    }
                }

                List<String> command = new ArrayList<>();
                command.add(cmd);

                if (redirectIndex != -1) {
                    outputFile = new File(parts.get(redirectIndex + 1));

                    for (int i = 1; i < redirectIndex; i++) {
                        command.add(parts.get(i));
                    }
                } else {
                    for (int i = 1; i < parts.size(); i++) {
                        command.add(parts.get(i));
                    }
                }

                ProcessBuilder pb = new ProcessBuilder(command);
                pb.directory(currentDirectory);

                if (outputFile != null) {
                    pb.redirectOutput(outputFile);
                    pb.redirectError(ProcessBuilder.Redirect.INHERIT);
                } else {
                    pb.inheritIO();
                }

                Process p = pb.start();
                p.waitFor();
            }
        }

        sc.close();
    }
}
