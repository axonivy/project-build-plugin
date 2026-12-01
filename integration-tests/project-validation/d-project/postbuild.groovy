def logFile = new File(buildLog)
if (!logFile.isFile()) {
  throw new FileNotFoundException("d-project validation log not found: ${logFile}")
}

def log = logFile.getText('UTF-8').replaceAll('\\u001B\\[[;\\d]*m', '')
def hasNoIssuesResult = log.readLines().any {
  it ==~ /\[INFO\] Project validation finished with no issues \(Duration: \d+ms\)/
}
if (!hasNoIssuesResult) {
  throw new IllegalStateException("d-project no-issues validation result not found in log: ${logFile}")
}

def errorLines = log.readLines().findAll { it.startsWith('[ERROR]') }
if (!errorLines.isEmpty()) {
  throw new IllegalStateException("d-project Maven log contains [ERROR] output:\n" + errorLines.join('\n'))
}

return true