import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Scanner;

public class Main {

    private static File currentDirectory = new File(System.getProperty("user.dir"));

    // Tracks background ("&") jobs so we can print "[N] PID" now and,
    // in a later stage, list them via the `jobs` builtin.
    private static final List<BackgroundJob> backgroundJobs = new ArrayList<>();
    private static int nextJobNumber = 1;

    private static class BackgroundJob {
        final int jobNumber;
        final long pid;
        final Process process;
        final String commandLine;

        BackgroundJob(int jobNumber, long pid, Process process, String commandLine) {
            this.jobNumber = jobNumber;
            this.pid = pid;
            this.process = process;
            this.commandLine = commandLine;
        }
    }

    private static String findExecutable(String command) {
        String pathEnv = System.getenv("PATH");
        if (pathEnv == null) {
            return null;
        }

        String[] dirs = pathEnv.split(File.pathSeparator);

        for (String dir : dirs) {
            File file = new File(dir, command);

            if (file.exists() && file.isFile() && file.canExecute()) {
                return file.getAbsolutePath();
            }
        }

        return null;
    }

    // Opens (and immediately closes) a file in either truncate or append
    // mode without writing anything to it. Used so that "2> file" / "2>> file"
    // still create the file (or preserve existing content, for append) even
    // when the builtin never actually writes anything to stderr.
    private static void touchFile(String path, boolean append) {
        try (FileOutputStream fos = new FileOutputStream(new File(path), append)) {
            // no-op: opening in append mode preserves existing content,
            // opening in truncate mode (append=false) clears it.
        } catch (IOException e) {
            e.printStackTrace();
        }
    }

    private static List<String> parseCommand(String input) {
        List<String> parts = new ArrayList<>();
        StringBuilder current = new StringBuilder();

        boolean inSingleQuote = false;
        boolean inDoubleQuote = false;

        for (int i = 0; i < input.length(); i++) {
            char c = input.charAt(i);

            // Backslash escaping outside quotes
            if (c == '\\') {

                // Outside quotes
                if (!inSingleQuote && !inDoubleQuote) {
                    if (i + 1 < input.length()) {
                        current.append(input.charAt(i + 1));
                        i++;
                    }
                    continue;
                }

                // Inside double quotes
                if (inDoubleQuote) {
                    if (i + 1 < input.length()) {
                        char next = input.charAt(i + 1);

                        if (next == '\\' || next == '"' || next == '$') {
                            current.append(next);
                            i++;
                            continue;
                        }
                    }
                }
            }

            if (c == '\'' && !inDoubleQuote) {
                inSingleQuote = !inSingleQuote;
                continue;
            }

            if (c == '"' && !inSingleQuote) {
                inDoubleQuote = !inDoubleQuote;
                continue;
            }

            if (Character.isWhitespace(c) && !inSingleQuote && !inDoubleQuote) {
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

    public static void main(String[] args) {
        Scanner scanner = new Scanner(System.in);

        while (true) {
            System.out.print("$ ");
            System.out.flush();

            if (!scanner.hasNextLine()) {
                break;
            }

            String input = scanner.nextLine();

            if (input.trim().isEmpty()) {
                continue;
            }

            List<String> parsed = parseCommand(input);
            String[] parts = parsed.toArray(new String[0]);

            boolean background = false;
            if (parts.length > 0 && parts[parts.length - 1].equals("&")) {
                background = true;
                parts = Arrays.copyOf(parts, parts.length - 1);
            }
            String redirectFile = null;
            String errorRedirectFile = null;
            boolean appendOutput = false;
            boolean appendError = false;
            List<String> cleanParts = new ArrayList<>();

            // Scan the whole token list so that both > and 2> can be
            // present in the same command (don't stop at the first one).
            for (int i = 0; i < parts.length; i++) {

                if (parts[i].equals(">") || parts[i].equals("1>")) {
                    if (i + 1 < parts.length) {
                        redirectFile = parts[i + 1];
                        appendOutput = false;
                        i++;
                    }
                    continue;
                }

                if (parts[i].equals(">>") || parts[i].equals("1>>")) {
                    if (i + 1 < parts.length) {
                        redirectFile = parts[i + 1];
                        appendOutput = true;
                        i++;
                    }
                    continue;
                }

                if (parts[i].equals("2>")) {
                    if (i + 1 < parts.length) {
                        errorRedirectFile = parts[i + 1];
                        appendError = false;
                        i++;
                    }
                    continue;
                }

                if (parts[i].equals("2>>")) {
                    if (i + 1 < parts.length) {
                        errorRedirectFile = parts[i + 1];
                        appendError = true;
                        i++;
                    }
                    continue;
                }

                cleanParts.add(parts[i]);
            }

            parts = cleanParts.toArray(new String[0]);

            if (parts.length == 0) {
                continue;
            }

            String command = parts[0];

            if (command.equals("exit")) {
                break;
            } else if (command.equals("pwd")) {
                try {
                    PrintStream out = System.out;
                    if (redirectFile != null) {
                        out =
                                new PrintStream(
                                        new FileOutputStream(new File(redirectFile), appendOutput));
                    }

                    out.println(currentDirectory.getAbsolutePath());

                    if (redirectFile != null) {
                        out.close();
                    }

                    // pwd never writes to stderr, but the redirection still
                    // needs to create the target file.
                    if (errorRedirectFile != null) {
                        touchFile(errorRedirectFile, appendError);
                    }
                } catch (IOException e) {
                    e.printStackTrace();
                }
            } else if (command.equals("cd")) {
                if (parts.length < 2) {
                    continue;
                }

                String path = parts[1];
                File target;

                if (path.equals("~")) {
                    target = new File(System.getenv("HOME"));
                } else if (new File(path).isAbsolute()) {
                    target = new File(path);
                } else {
                    target = new File(currentDirectory, path);
                }

                String errorMsg = null;

                try {
                    target = target.getCanonicalFile();

                    if (target.exists() && target.isDirectory()) {
                        currentDirectory = target;
                    } else {
                        errorMsg = "cd: " + path + ": No such file or directory";
                    }
                } catch (IOException e) {
                    errorMsg = "cd: " + path + ": No such file or directory";
                }

                try {
                    if (errorMsg != null) {
                        PrintStream out = System.out;
                        if (redirectFile != null) {
                            out =
                                    new PrintStream(
                                            new FileOutputStream(
                                                    new File(redirectFile), appendOutput));
                        }
                        out.println(errorMsg);
                        if (redirectFile != null) {
                            out.close();
                        }
                        if (errorRedirectFile != null) {
                            touchFile(errorRedirectFile, appendError);
                        }
                    } else {
                        if (redirectFile != null) {
                            touchFile(redirectFile, appendOutput);
                        }
                        if (errorRedirectFile != null) {
                            touchFile(errorRedirectFile, appendError);
                        }
                    }
                } catch (IOException e) {
                    e.printStackTrace();
                }
            } else if (command.equals("echo")) {

                PrintStream out = System.out;

                try {
                    if (redirectFile != null) {
                        out =
                                new PrintStream(
                                        new FileOutputStream(new File(redirectFile), appendOutput));
                    }

                    // echo never writes to stderr, but the redirection still
                    // needs to create the target file.
                    if (errorRedirectFile != null) {
                        touchFile(errorRedirectFile, appendError);
                    }

                    for (int i = 1; i < parts.length; i++) {
                        if (i > 1) {
                            out.print(" ");
                        }
                        out.print(parts[i]);
                    }
                    out.println();

                    if (redirectFile != null) {
                        out.close();
                    }

                } catch (IOException e) {
                    e.printStackTrace();
                }
            } else if (command.equals("jobs")) {
                try {
                    PrintStream out = System.out;
                    if (redirectFile != null) {
                        out =
                                new PrintStream(
                                        new FileOutputStream(new File(redirectFile), appendOutput));
                    }

                    int lastIndex = backgroundJobs.size() - 1;
                    List<BackgroundJob> finished = new ArrayList<>();

                    for (int i = 0; i < backgroundJobs.size(); i++) {
                        BackgroundJob job = backgroundJobs.get(i);

                        String marker;
                        if (i == lastIndex) {
                            marker = "+";
                        } else if (i == lastIndex - 1) {
                            marker = "-";
                        } else {
                            marker = " ";
                        }

                        // isAlive() checks the process status without blocking
                        // (Java's equivalent of waitpid(pid, &status, WNOHANG)).
                        boolean running = job.process.isAlive();
                        String status = running ? "Running" : "Done";

                        String line =
                                "["
                                        + job.jobNumber
                                        + "]"
                                        + marker
                                        + "  "
                                        + String.format("%-24s", status)
                                        + job.commandLine;
                        if (running) {
                            line += " &";
                        }
                        out.println(line);

                        if (!running) {
                            finished.add(job);
                        }
                    }

                    // Reap: a job is shown as "Done" exactly once, then removed.
                    backgroundJobs.removeAll(finished);

                    if (redirectFile != null) {
                        out.close();
                    }

                    if (errorRedirectFile != null) {
                        touchFile(errorRedirectFile, appendError);
                    }
                } catch (IOException e) {
                    e.printStackTrace();
                }
            } else if (command.equals("type")) {
                if (parts.length < 2) {
                    continue;
                }

                String arg = parts[1];
                String result;

                if (arg.equals("echo")
                        || arg.equals("exit")
                        || arg.equals("type")
                        || arg.equals("pwd")
                        || arg.equals("cd")
                        || arg.equals("jobs")) {
                    result = arg + " is a shell builtin";
                } else {
                    String executable = findExecutable(arg);

                    if (executable != null) {
                        result = arg + " is " + executable;
                    } else {
                        result = arg + ": not found";
                    }
                }

                try {
                    PrintStream out = System.out;
                    if (redirectFile != null) {
                        out =
                                new PrintStream(
                                        new FileOutputStream(new File(redirectFile), appendOutput));
                    }

                    out.println(result);

                    if (redirectFile != null) {
                        out.close();
                    }

                    if (errorRedirectFile != null) {
                        touchFile(errorRedirectFile, appendError);
                    }
                } catch (IOException e) {
                    e.printStackTrace();
                }
            } else {
                String executable = findExecutable(command);

                if (executable != null) {
                    try {
                        ProcessBuilder pb = new ProcessBuilder(Arrays.asList(parts));
                        pb.directory(currentDirectory);

                        if (redirectFile != null) {
                            ProcessBuilder.Redirect redirect =
                                    appendOutput
                                            ? ProcessBuilder.Redirect.appendTo(
                                                    new File(redirectFile))
                                            : ProcessBuilder.Redirect.to(new File(redirectFile));
                            pb.redirectOutput(redirect);
                        }

                        if (errorRedirectFile != null) {
                            ProcessBuilder.Redirect redirect =
                                    appendError
                                            ? ProcessBuilder.Redirect.appendTo(
                                                    new File(errorRedirectFile))
                                            : ProcessBuilder.Redirect.to(
                                                    new File(errorRedirectFile));
                            pb.redirectError(redirect);
                        }

                        if (redirectFile == null && errorRedirectFile == null) {
                            pb.inheritIO();
                        } else {
                            if (redirectFile == null) {
                                pb.redirectOutput(ProcessBuilder.Redirect.INHERIT);
                            }

                            if (errorRedirectFile == null) {
                                pb.redirectError(ProcessBuilder.Redirect.INHERIT);
                            }
                        }

                        Process process = pb.start();

                        if (background) {
                            int jobNumber = nextJobNumber++;
                            backgroundJobs.add(
                                    new BackgroundJob(
                                            jobNumber,
                                            process.pid(),
                                            process,
                                            String.join(" ", parts)));
                            System.out.println("[" + jobNumber + "] " + process.pid());
                        } else {
                            process.waitFor();
                        }

                    } catch (IOException | InterruptedException e) {
                        e.printStackTrace();
                    }
                } else {
                    System.out.println(command + ": command not found");
                }
            }
        }

        scanner.close();
    }
}
