  auto result = env->CallStatic${jniCall}Method(clazz, call_context.method_id()${arguments});
  ${returnStatement}
