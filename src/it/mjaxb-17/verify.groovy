// The only file in src/main/xsd is a .txt file, which the standard exclude filters remove,
// so the build fails because it finds no schemas, not because xjc parses the text file.
def log = new File(basedir, 'build.log').text
assert log.contains('No XSD files found. Please check your plugin configuration.')
assert log.contains('NoSchemasException')
assert !log.contains('Content is not allowed in prolog')
