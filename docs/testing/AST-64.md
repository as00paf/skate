# AST-64: CPU meshes of models named by an absolute project path

## No separate hand test

Before this fix, the editor's `CpuMeshSource.forRegistry` couldn't read a model named by an absolute path inside the
project, which is how loaded scenes store model paths. So a prop made from a project model didn't shatter at runtime
in the editor. The fix is visible only through that shattering, which TLG-46's test steps cover.

`ModelCpuMeshesTest.Editor_ReadsAModelGivenByItsAbsoluteProjectPath` checks that the editor reads a model by its
absolute project path and still refuses a model outside the project.
