using System.Reflection;
using Xunit;

// Finds every [Fact] and [Theory] in this assembly and runs it, a fresh instance of its class each time.
// Pass a word to run only the tests whose name has it in: dotnet run -- Countdown
var filter = args.FirstOrDefault();
int passed = 0, skipped = 0;
var failures = new List<string>();

foreach (var type in Assembly.GetExecutingAssembly().GetTypes().Where(t => t.IsClass && !t.IsAbstract).OrderBy(t => t.FullName))
{
    foreach (var method in type.GetMethods(BindingFlags.Public | BindingFlags.Instance | BindingFlags.DeclaredOnly))
    {
        var fact = method.GetCustomAttribute<FactAttribute>();
        if (fact == null) continue;

        string name = $"{type.Name}.{method.Name}";
        if (filter != null && !name.Contains(filter, StringComparison.OrdinalIgnoreCase)) continue;

        if (fact.Skip != null) { skipped++; continue; }

        var cases = method.GetCustomAttributes<InlineDataAttribute>().Select(d => d.Data).ToList();
        if (cases.Count == 0) cases.Add(Array.Empty<object?>());

        foreach (var data in cases)
        {
            string label = data.Length == 0 ? name : $"{name}({string.Join(", ", data.Select(d => d ?? "null"))})";
            object? instance = null;

            try
            {
                instance = Activator.CreateInstance(type);
                var parameters = method.GetParameters();
                var values = data.Select((d, i) => i < parameters.Length ? Coerce(d, parameters[i].ParameterType) : d).ToArray();
                var result = method.Invoke(instance, values);
                if (result is Task task) task.GetAwaiter().GetResult();
                passed++;
            }
            catch (Exception e)
            {
                var inner = e is TargetInvocationException t && t.InnerException != null ? t.InnerException : e;
                failures.Add($"FAIL {label}\n  {inner.GetType().Name}: {inner.Message.Replace("\n", "\n  ")}");
            }
            finally
            {
                (instance as IDisposable)?.Dispose();
            }
        }
    }
}

foreach (var failure in failures) Console.WriteLine(failure);
Console.WriteLine($"\n{passed} passed, {failures.Count} failed, {skipped} skipped");
return failures.Count == 0 ? 0 : 1;

static object? Coerce(object? value, Type to)
{
    if (value == null) return null;
    var target = Nullable.GetUnderlyingType(to) ?? to;
    if (target.IsInstanceOfType(value)) return value;
    if (target.IsEnum) return Enum.ToObject(target, value);
    return Convert.ChangeType(value, target, System.Globalization.CultureInfo.InvariantCulture);
}
