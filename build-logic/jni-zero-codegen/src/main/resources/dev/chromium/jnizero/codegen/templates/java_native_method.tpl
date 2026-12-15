  private static native ${nativeReturnType} native${capitalizedMethodName}(${nativeParameters});

  @Override
${pointerCastAnnotation}  public ${returnType} ${methodName}(${parameters}) {
    ${returnStatement}native${capitalizedMethodName}(${arguments});
  }
