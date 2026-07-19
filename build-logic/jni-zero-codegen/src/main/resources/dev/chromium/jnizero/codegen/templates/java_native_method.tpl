  private static native ${nativeReturnType} native${capitalizedMethodName}(${nativeParameters});

  @Override
  public ${returnType} ${methodName}(${parameters}) {
    ${returnStatement}native${capitalizedMethodName}(${arguments});
  }
