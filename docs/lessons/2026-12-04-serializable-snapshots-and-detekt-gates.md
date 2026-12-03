# Serializable snapshot과 Detekt 게이트 lesson

## 배경

Issue #717의 공개 `Serializable` 모델과 Issue #720의 정적 분석 게이트를
동시에 보강했다. 컬렉션을 받는 public 모델은 호출자가 소유한 mutable
collection을 그대로 보관하면 생성 뒤에도 결과가 바뀌고, Java
deserialization은 Kotlin 생성자와 `init` 검증을 우회할 수 있다. 또한 root
`detekt`만 실행되면 published module의 소스가 실제 분석 대상에서 빠질 수
있다.

## 재발 원인과 결정

- 생성자 입력 `List`/`Set`/`Map`을 그대로 참조하는 구현은 caller mutation을
  public 상태로 전파했다. 생성 시 defensive snapshot과 unmodifiable view를
  만들고 `copy`에도 같은 경계를 적용한다.
- `Serializable` 객체의 invariant는 생성 시점만으로 충분하지 않다. 기존
  공개 value contract(`componentN`, `copy`, `equals`, `hashCode`, `toString`)
  와 ABI를 유지한 채 `readResolve`에서 `copy()`를 호출해 생성자 검증을 다시
  통과하도록 한다.
- Detekt 적용 범위는 published Kotlin module로 고정하고, module별 baseline과
  merged Checkstyle 보고서를 사용한다. non-published examples/benchmark의
  기존 위반은 published-module 게이트를 가리지 않도록 별도 범위로 둔다.

## 검증 규칙

1. mutable 입력을 생성 후 비우는 RED 테스트를 먼저 추가한다.
2. Java serialization round-trip에서 reflection으로 invariant를 훼손한 뒤
   deserialization이 실패하는지 확인한다.
3. targeted module test, 전체 `test`, `checkProductionAbi`, module Detekt와
   non-empty merged report를 순서대로 실행한다.
4. baseline 항목은 기존 위반을 숨기는 영구 면허가 아니며, 해당 위반을
   고칠 때마다 제거한다.

## 근거

- Issue #717: Serializable public model snapshot 및 deserialization 검증
- Issue #720: published module Detekt 실행과 merged report CI gate
- RED: `/tmp/image-serializable-red.log`, `/tmp/image-vips-red.log`
- GREEN: targeted tests, `./gradlew test`, `./gradlew checkProductionAbi detekt`
