package edu.javaschool.visualization;


/**
 * Requirements
**Score: 100/100 after your self-correction.** All three outputs are correct.

```
Default
Exception caught
Done
```

Remember, `a` is an empty Optional object, not a null reference. In contrast, `flatMap()` throws a `NullPointerException` when its mapping function returns null.

🟢 **Concept completed: Null handling in&#x20;**`map()`**&#x20;vs&#x20;**`flatMap()`**.**

## **Final Optional exercise — practical coding**

Instead of predicting outputs, this time I want you to implement a method yourself.

Consider these two records:

```
record Manager(String name) {}

record Employee(String name, Manager manager) {}
```

Complete the following method:

```
public String getManagerName(Optional<Employee> employee) {

    // Implement your logic here

}
```

### **Requirements**

- Extract the employee's manager.
- Extract the manager's name.
- Remove surrounding spaces.
- Reject empty names.
- Convert valid names to uppercase.
- Return `"NOT ASSIGNED"` if any required value is missing.

### **Expected results**

| Employee's manager        | Expected output |
| ------------------------- | --------------- |
| `new Manager("  John  ")` | `JOHN`          |
| `new Manager("  ")`       | `NOT ASSIGNED`  |
| `new Manager(null)`       | `NOT ASSIGNED`  |
| `null`                    | `NOT ASSIGNED`  |
| Empty employee Optional   | `NOT ASSIGNED`  |

**Restriction:** Use Optional method chaining without `if`, `else`, explicit null checks or `get()`.

Write the complete method. I'll evaluate your implementation out of 100.

**Notion progress:** All recent scores, examples, mistakes and corrections have been saved and verified. Once you complete this exercise, we'll assess your overall Optional proficiency.
 */
public class Optional {
    record Manager(String name) {}
    record Employee(String name, Manager manager) {}
    public String getManagerName(Optional<Employee> employee) {
     return employee.map(e -> 
        e.manager
    )
     .map(m -> m.name)
     .map(String::trim)
     .filter(v -> !v.isEmpty())
     .map(String::toUpperCase)
     .orElse("NOT ASSIGNED");
    }

    public static void main(String[] args) {
        System.out.println(new Optional().getManagerName(java.util.Optional.of(new Employee("Alice", new Manager("  John  ")))));
        System.out.println(new Optional().getManagerName(java.util.Optional.of(new Employee("Alice", new Manager("  ")))));
        System.out.println(new Optional().getManagerName(java.util.Optional.of(new Employee("Alice", new Manager(null)))));
        System.out.println(new Optional().getManagerName(java.util.Optional.of(new Employee("Alice", null))));
        System.out.println(new Optional().getManagerName(java.util.Optional.empty()));

    }
    // public static void main(String[] args) {
        // record Manager(String name) {}

        // record Employee(String name, Manager manager) {}

        // public String getManagerName(Optional<Employee> employee) {
        //     return employee.map(e -> { 
        //         return e.manager;
        //     })
        //     .map(m -> m.name().trim())
        //     .filter(v -> !v.isEmpty())
        //     .map(String::toUpperCase)
        //     .orElse("NOT ASSIGNED");
        // }
    // }

}
